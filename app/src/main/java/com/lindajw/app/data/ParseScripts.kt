package com.lindajw.app.data

/** 同源页面就绪后执行的只读 DOM 解析脚本；JSON 查询由 AcademicApi 负责。 */
object ParseScripts {

    /** 课表页解析，返回对象 JSON。 */
    val TIMETABLE_JS = """
(function(){
  function opts(sel){
    var el=document.querySelector(sel);
    if(!el) return [];
    var out=[];
    for(var i=0;i<el.options.length;i++){
      var o=el.options[i];
      out.push({v:o.value,t:(o.textContent||'').trim()});
    }
    return out;
  }
  var slots=[],slotSections=[],courses=[];
  function weekRanges(time){
    var out=[];
    var body=time.replace(/\[[^\]]*\]/g,'');
    var zh=body.match(/([0-9,\-~、，\s]+)周/);
    if(zh){
      var parts=zh[1].split(/[,，、]/);
      for(var i=0;i<parts.length;i++){
        var p=parts[i].replace(/\s+/g,'');
        if(!p) continue;
        var r=p.match(/(\d+)\s*[-~]\s*(\d+)/);
        if(r){
          var a=parseInt(r[1],10), b=parseInt(r[2],10);
          if(b<a){ var t=a; a=b; b=t; }
          out.push({ws:a,we:b});
        }else{
          var s=p.match(/(\d+)/);
          if(s){ var v=parseInt(s[1],10); out.push({ws:v,we:v}); }
        }
      }
    }
    if(!out.length) out.push({ws:0,we:0});
    return out;
  }
  var table=document.querySelector('table.qz-weeklyTable');
  if(table){
    var rows=table.rows;
    var occupied={};
    for(var r=1;r<rows.length;r++){
      var cells=rows[r].cells;
      if(!cells||cells.length<2) continue;
      var axis=cells[0];
      var tEl=axis.querySelector('.index-title');
      var dEl=axis.querySelector('.index-detailtext');
      var slotName=(tEl?tEl.textContent:(axis.textContent||'')).replace(/\s+/g,' ').trim();
      var slotDetail=(dEl?dEl.textContent:'').replace(/\s+/g,' ').trim();
      slots.push(slotName);
      slotSections.push(slotDetail);
      var slotIdx=slots.length-1;
      var col=0;
      for(var c=0;c<cells.length;c++){
        while((occupied[col]||0)>0) col++;
        var cs=cells[c].colSpan||1;
        var rs=cells[c].rowSpan||1;
        var day=col;
        if(rs>1){ for(var q=0;q<cs;q++) occupied[col+q]=rs; }
        col+=cs;
        if(c===0||day<1||day>7) continue;
        var ul=cells[c].querySelector('ul[name=kbdataUl]');
        if(!ul) continue;
        var items=ul.querySelectorAll('li.courselists-item');
        for(var k=0;k<items.length;k++){
          var li=items[k];
          var nameEl=li.querySelector('.qz-hasCourse-title');
          var abbrEl=li.querySelector('.qz-hasCourse-abbrinfo');
          var codeEl=li.querySelector('span[name=kchSpan]');
          var fullEl=li.querySelector('.qz-hasCourse-fullinfo');
          var name=nameEl?nameEl.textContent.trim():'';
          var abbr=abbrEl?abbrEl.textContent.trim():'';
          var code=codeEl?codeEl.textContent.replace('课程编号','').replace(/[;：:]/g,'').trim():'';
          var full=fullEl?fullEl.textContent.trim():'';
          var time=(abbr.match(/时间[:：]([^;；]*)/)||['',''])[1].trim();
          var teacher=(abbr.match(/老师[:：]([^;；]*)/)||['',''])[1].trim();
          var room=(abbr.match(/地点[:：]([^;；]*)/)||['',''])[1].trim();
          var ss=0,se=0;
          var sm=time.match(/\[(\d+)\s*[-~]\s*(\d+)\s*节\]/);
          if(sm){ ss=parseInt(sm[1],10); se=parseInt(sm[2],10); }
          else{
            var s1=time.match(/\[(\d+)\s*节\]/);
            if(s1){ ss=parseInt(s1[1],10); se=ss; }
          }
          var wr=weekRanges(time);
          if(name){
            for(var wi=0;wi<wr.length;wi++){
              courses.push({name:name,slot:slotIdx,day:day,weeksText:time,weekStart:wr[wi].ws,weekEnd:wr[wi].we,sectionStart:ss,sectionEnd:se,teacher:teacher,room:room,code:code,extra:full});
            }
          }
        }
      }
      var nextOccupied={};
      for(var key in occupied){ if((occupied[key]-1)>0) nextOccupied[key]=occupied[key]-1; }
      occupied=nextOccupied;
    }
  }
  var xq=document.querySelector('#xnxq01id');
  var zc=document.querySelector('#zc');
  var kbj=document.querySelector('#kbjcmsid');
  var ex='';
  try{
    var sf=document.querySelector('#searchFrom');
    if(sf && sf.baseUrl){
      ex='/jsxsd/xskb/xskb_print.do?viweType=0&showallprint=1&showkchprint=0&showkink=0&showfzmprint=0'
        +'&baseUrl='+encodeURIComponent(sf.baseUrl.value)
        +'&xsflMapListJsonStr='+encodeURIComponent(sf.xsflMapListJsonStr.value)
        +'&xnxq01id='+encodeURIComponent(sf.xnxq01id.value)
        +'&zc='+encodeURIComponent(sf.zc.value)
        +'&kbjcmsid='+encodeURIComponent(sf.kbjcmsid.value);
    }
  }catch(e){}
  return {
    isLogin:(document.title||'').indexOf('登录')>=0 || !document.querySelector('#searchFrom'),
    terms:opts('#xnxq01id'),
    selectedTerm:xq?xq.value:'',
    campuses:opts('#kbjcmsid'),
    selectedCampus:kbj?kbj.value:'',
    maxWeek:zc?Math.max(zc.options.length-1,1):25,
    slots:slots,
    slotSections:slotSections,
    courses:courses,
    exportUrl:ex
  };
})()
""".trimIndent()

    /** 从主页文本"第N周"提取当前周，作为周次与日期对应的锚点。 */
    val WEEK_JS = """
(function(){
  var m=(document.body?document.body.textContent:'').match(/第\s*(\d+)\s*周/);
  return { week: m? parseInt(m[1],10) : 0, title: document.title };
})()
""".trimIndent()

    /** 成绩详情页分项分数：.score-item 为分项，.total-score 为总成绩，.note 为说明。 */
    val GRADE_SCORES_JS = """
(function(){
  function clean(s){ return (s||'').replace(/\s+/g,' ').trim(); }
  var out={items:[],total:'',note:'',ok:false};
  try{
    var nodes=document.querySelectorAll('.score-item');
    for(var i=0;i<nodes.length;i++){
      var t=clean(nodes[i].textContent||'');
      if(t) out.items.push(t);
    }
    var tt=document.querySelector('.total-score'); if(tt) out.total=clean(tt.textContent||'');
    var nt=document.querySelector('.note'); if(nt) out.note=clean(nt.textContent||'');
    out.ok=out.items.length>0||!!out.total||!!out.note;
  }catch(e){}
  return out;
})()
""".trimIndent()

    /**
     * 登录状态检测：出现登录表单或标题含"登录"即未登录；
     * 具备主页特征且无表单才算已登录。
     */
    val LOGIN_CHECK_JS = """
(function(){
  var title=document.title||'';
  var loginForm=!!(document.getElementById('userAccount')&&document.getElementById('userPassword'));
  var titleLogin=title.indexOf('登录')>=0;
  var person=document.getElementById('person')!=null;
  var mainFrame=document.querySelector('#searchFrom')!=null || document.querySelector('[name=frame_main]')!=null;
  var ok=!loginForm && !titleLogin && (person || mainFrame || (title.indexOf('教务')>=0 && title.indexOf('登录')<0));
  var term='';
  if(ok){
    var text=(document.body?document.body.textContent:'')+' '+title;
    text=text.replace(/\s+/g,' ');
    var m=text.match(/(20\d{2})\s*[-—_/]\s*(20\d{2})\s*学?年?\s*第?\s*([123])\s*学?期?/) ||
          text.match(/(20\d{2})\s*[-—_/]\s*(20\d{2})\s*[-—_/]\s*([123])(?!\d)/) ||
          text.match(/(20\d{2})\s*[-—_/]\s*(20\d{2})\s*学?年?/);
    if(m) term=m[1]+'-'+m[2]+(m[3]?'-'+m[3]:'');
  }
    return {ok:ok,title:title,term:term};
})()
""".trimIndent()

    /** 首页通知列表：#ggtz 内点击入口为 gotoTzgg('<公告 id>') 的条目。 */
    val NOTICE_LIST_JS = """
(function(){
  function clean(s){ return (s||'').replace(/\s+/g,' ').trim(); }
  var box=document.querySelector('#ggtz');
  var isLogin=(document.title||'').indexOf('登录')>=0 || !box;
  var items=[];
  if(box){
    var nodes=box.querySelectorAll('li[onclick*="gotoTzgg"]');
    for(var i=0;i<nodes.length;i++){
      var li=nodes[i];
      var m=(li.getAttribute('onclick')||'').match(/gotoTzgg\(\s*['"]([^'"]+)['"]\s*\)/);
      if(!m) continue;
      var t=li.querySelector('.rightBox-title');
      var s=li.querySelector('.rightBox-detailtext');
      var b=li.querySelector('.left-box');
      items.push({
        id:m[1],
        title:clean(t?(t.getAttribute('title')||t.textContent):''),
        badge:clean(b?b.textContent:''),
        subtitle:clean(s?s.textContent:'')
      });
    }
  }
  return {isLogin:isLogin,items:items};
})()
""".trimIndent()

    /**
     * 学籍卡片个人信息：头部 .detiailtextItem 提供院系/专业/学制/班级/学号，
     * 表单中标签为「姓名」的只读输入框提供姓名；仅读取 DOM，不缓存个人数据。
     */
    val STUDENT_PROFILE_JS = """
(function(){
  function clean(s){ return (s||'').replace(/\s+/g,' ').trim(); }
  var title=document.title||'';
  var loginForm=!!(document.getElementById('userAccount')&&document.getElementById('userPassword'));
  var isLogin=loginForm || title.indexOf('登录')>=0;
  var out={name:'',studentId:'',college:'',major:'',className:'',studyLength:'',isLogin:isLogin};
  var spans=document.querySelectorAll('.HeaderContentDetailtext .detiailtextItem');
  for(var i=0;i<spans.length;i++){
    var t=clean(spans[i].textContent).replace(/[:：]+$/,'');
    var idx=t.search(/[:：]/);
    if(idx<0) continue;
    var k=clean(t.slice(0,idx)), v=clean(t.slice(idx+1));
    if(!v) continue;
    if(k==='学号') out.studentId=v;
    else if(k==='院系') out.college=v;
    else if(k==='专业') out.major=v;
    else if(k==='班级') out.className=v;
    else if(k==='学制') out.studyLength=v;
  }
  var items=document.querySelectorAll('.layui-form-item');
  for(var j=0;j<items.length;j++){
    var lab=items[j].querySelector('label.layui-form-label');
    if(!lab || clean(lab.textContent)!=='姓名') continue;
    var input=items[j].querySelector('.layui-input-block input');
    if(input) out.name=clean(input.value);
    break;
  }
  if(!out.name){
    var headerName=document.querySelector('.right-person > p');
    if(headerName) out.name=clean(headerName.textContent);
  }
  return out;
})()
""".trimIndent()

    /** 公告详情：.qz-gonggaoxiangqing 内的标题、元信息、正文与附件链接。 */
    val NOTICE_DETAIL_JS = """
(function(){
  function clean(s){ return (s||'').replace(/\s+/g,' ').trim(); }
  var root=document.querySelector('.qz-gonggaoxiangqing');
  var isLogin=(document.title||'').indexOf('登录')>=0;
  if(!root) return {ok:false,isLogin:isLogin,title:'',meta:[],contentHtml:'',attachments:[]};
  var titleEl=root.querySelector('.header-item-title');
  var meta=[];
  var rows=root.querySelectorAll('.header-info-group .info-items');
  for(var i=0;i<rows.length;i++){
    var ls=rows[i].querySelectorAll('label');
    var k=clean(ls[0]?ls[0].textContent:'').replace(/[:：]+$/,'');
    var v=clean(ls[1]?ls[1].textContent:'');
    if(!v && ls.length<2) v=clean(rows[i].textContent).replace(k,'').replace(/^[:：]\s*/,'').trim();
    if(k||v) meta.push({k:k,v:v});
  }
  var contentEl=root.querySelector('.content-item');
  var attachments=[];
  var links=root.querySelectorAll('.download-item a[href]');
  for(var j=0;j<links.length;j++){
    var a=links[j];
    var href=a.getAttribute('href')||'';
    if(!href) continue;
    attachments.push({label:clean(a.textContent||a.getAttribute('title')),href:href});
  }
  return {
    ok:true,
    isLogin:isLogin,
    title:clean(titleEl?titleEl.textContent:''),
    meta:meta,
    contentHtml:contentEl?contentEl.innerHTML:'',
    attachments:attachments
  };
})()
""".trimIndent()
}
