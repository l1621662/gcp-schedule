package edu.gcp.schedule.data.jw

/** 只读取页面已展示的其他课程；无固定时间，不伪造星期和节次。 */
object CampusPageExtract {
    const val OTHER_JS = """
(function(){
  var result=[];
  var rows=document.querySelectorAll('tr');
  function text(el){return el?(el.textContent||'').replace(/\s+/g,' ').trim():'';}
  for(var i=0;i<rows.length;i++){
    var row=rows[i];
    if(!/^其[他它]课程/.test(text(row.querySelector('th,td'))))continue;
    var blocks=row.querySelectorAll('.timetable_con');
    for(var j=0;j<blocks.length;j++){
      var c=blocks[j],name=text(c.querySelector('.title')),weeks='',room='',teacher='';
      var ps=c.querySelectorAll('p');
      for(var k=0;k<ps.length;k++){
        var p=ps[k],label=p.querySelector('[title]'),title=label?label.getAttribute('title'):'';
        var fonts=p.querySelectorAll('font'),value=fonts.length?text(fonts[fonts.length-1]):text(p);
        if(/周|时间/.test(title))weeks=value;
        else if(/地点|教室/.test(title))room=value;
        else if(/教师|老师/.test(title))teacher=value;
      }
      if(name)result.push({name:name,weeks:weeks,room:room,teacher:teacher});
    }
    // 正方也会把这些课程直接拼成一段文字，而不是 timetable_con 卡片。
    // 使用 textContent 保留原文，交给 Kotlin 解析，避免无空格时丢课名或教师。
    if(!blocks.length)result.push({raw:text(row)});
  }
  if(!result.length){
    // 部分版本把页脚放在表格外；选最内层的完整文本容器，避免重复读取父容器。
    var candidates=document.querySelectorAll('td,div,p');
    for(var n=candidates.length-1;n>=0;n--){
      var value=text(candidates[n]);
      if(/^其[他它]课程\s*[:：]/.test(value)&&value.indexOf('/')>=0){
        result.push({raw:value});break;
      }
    }
  }
  return JSON.stringify(result);
})()
"""

    /** 正方 jqGrid 的当前筛选条件与分页；不改变用户页面、不同学期不混合。 */
    const val EXAMS_JS = """
(function(){
 window.__campusExams=null;
 (async function(){try{
   var form=new URLSearchParams(new FormData(document.querySelector('form')||document.createElement('form')));
   ['xnm','xqm'].forEach(function(k){var e=document.getElementById(k);if(e)form.set(k,e.value);});
   var url=new URL(location.href);url.searchParams.set('doType','query');
   var grid=document.querySelector('table.ui-jqgrid-btable');
   if(grid&&window.jQuery&&window.jQuery.fn.jqGrid){
     var params=window.jQuery(grid).jqGrid('getGridParam');
     if(params&&params.url){
       var gridUrl=new URL(params.url,location.href);
       if(gridUrl.origin!==location.origin)throw new Error('考试接口必须与教务同源');
       url=gridUrl;
     }
     var postData=params&&params.postData;
     if(postData)Object.keys(postData).forEach(function(k){
       var v=postData[k];if(typeof v==='function')v=v();
       if(v!==null&&v!==undefined)form.set(k,String(v));
     });
   }
   var xn=form.get('xnm'),xq=form.get('xqm');
   var termNo=({'3':'1','12':'2','16':'3'})[xq];
   if(!/^\d{4}$/.test(xn||'')||!termNo)throw new Error('请先在教务页面选择具体学年与学期');
   var term=xn+'-'+(Number(xn)+1)+'-'+termNo;
   var all=[],page=1;
   while(page<=50){
     form.set('queryModel.showCount','200');form.set('queryModel.currentPage',String(page));
     var r=await fetch(url.href,{method:'POST',credentials:'same-origin',headers:{'X-Requested-With':'XMLHttpRequest'},body:form});
     if(!r.ok)throw new Error('HTTP '+r.status);
     var data=await r.json();
     if(!data||!Array.isArray(data.items))throw new Error('未识别考试数据，请确认已打开考试信息查询');
     all=all.concat(data.items);
     if(page>=Number(data.totalPage||1))break;
     page++;
   }
   if(page>50)throw new Error('考试数据超过分页限制');
   window.__campusExams=JSON.stringify({term:term,items:all});
 }catch(e){window.__campusExams='ERR:'+String(e);}})();
})()
"""
    const val READ_EXAMS_JS = "window.__campusExams===null?'':String(window.__campusExams)"
}
