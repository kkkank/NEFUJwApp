package com.lindajw.app.data

import org.json.JSONObject

/**
 * 注入 WebView 执行的只读解析脚本，依据教务页面 DOM 结构提取数据。
 * - 课表：table.qz-weeklyTable，课程项位于 ul[name=kbdataUl] > li.courselists-item，
 *   详情 span 文本格式为 "老师:xx;时间:6-11周[1-2节];地点:xx"。
 * - 考试：含 thead 的结果表格 + #xnxqid / #xqlb 两个下拉。
 */
object ParseScripts {

    /**
     * 渲染就绪探针：数据行、layui 缓存或空结果提示任一出现即视为渲染完成。
     * 供 fetchJson 两段式加载轮询使用。
     */
    val RENDER_READY_JS = """
(function(){
  try{
    var tables=document.querySelectorAll('.layui-table');
    for(var t=0;t<tables.length;t++){
      var trs=tables[t].querySelectorAll('tbody tr');
      for(var r=0;r<trs.length;r++){
        if(trs[r].querySelectorAll('td').length>=10) return 'true';
      }
    }
  }catch(e){}
  try{
    if(window.layui&&window.layui.table&&window.layui.table.cache){
      var c=window.layui.table.cache;
      for(var id in c){ if(c[id]&&c[id].length>0) return 'true'; }
    }
  }catch(e){}
  try{
    var b=(document.body&&(document.body.innerText||document.body.textContent))||'';
    if(b.indexOf('无数据')>=0||b.indexOf('暂无')>=0||b.indexOf('没有查询到')>=0||b.indexOf('无记录')>=0) return 'true';
  }catch(e){}
  return 'false';
})()
""".trimIndent()

    /** 分数就绪探针：主文档或同源 iframe 出现分项 / 总成绩 / 说明节点即就绪。 */
    val SCORE_READY_JS = """
(function(){
  function has(doc){
    try{
      return doc.querySelector('.score-item')||doc.querySelector('.total-score')||doc.querySelector('.note');
    }catch(e){ return false; }
  }
  if(has(document)) return 'true';
  try{
    var ifs=document.querySelectorAll('iframe');
    for(var i=0;i<ifs.length;i++){ if(has(ifs[i].contentDocument)) return 'true'; }
  }catch(e){}
  return 'false';
})()
""".trimIndent()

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

    /** 考试第一段：调用页面自带的 reloadTable 触发查询，缺省参数取当前下拉框值。 */
    fun examTriggerJs(term: String?, category: String?): String = """
(function(){
  try{
    var sel=document.querySelector('#xnxqid');
    var sel2=document.querySelector('#xqlb');
    function hasOpt(el,v){
      if(!el||!v) return false;
      for(var i=0;i<el.options.length;i++){ if(el.options[i].value===v) return true; }
      return false;
    }
    var term='__TERM__';
    var cat='__CAT__';
    if(term && !hasOpt(sel,term)) term='';
    if(term && sel) sel.value=term;
    if(!term&&sel) term=sel.value;
    if(cat && !hasOpt(sel2,cat)) cat='';
    if(cat && sel2) sel2.value=cat;
    if(!cat&&sel2) cat=sel2.value;
    if(!window.reloadTable) return {triggered:false,err:'reloadTable missing',term:term};
    window.reloadTable({tableId:'dataTable',searchId:'dataSearch',url:'/jsxsd/xsks/xsksap_list',curr:1,params:{xnxqid:term,xqlb:cat}});
    return {triggered:true,term:term,cat:cat};
  }catch(e){ return {triggered:false,err:String(e)}; }
})()
""".trimIndent()
        .replace("__TERM__", term ?: "")
        .replace("__CAT__", category ?: "")

    /**
     * 考试第二段：解析渲染完成的表格。
     * .layui-table 行 14 格 = 序号 + 12 字段 + 操作列，
     * 字段顺序 ksxq/kssj/ksjc_text/js_mc/kch/kskcmc/jsxm/zwh/zkzh/ksccmc/kslxmc/bzywmc。
     */
    val EXAM_COLLECT_JS = """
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
  var headers=['序号','考试校区','考试时间','考试节次','考场','课程编号','课程名称','授课教师','座位号','准考证号','考试场次','考试类型','备注'];
  var out={isLogin:(document.title||'').indexOf('登录')>=0,terms:opts('#xnxqid'),categories:opts('#xqlb'),headers:headers,rows:[],error:'',diag:''};
  var sel=document.querySelector('#xnxqid');
  out.selectedTerm=sel?sel.value:'';
  var tables=document.querySelectorAll('.layui-table');
  var target=null;
  for(var t=0;t<tables.length;t++){
    var trs=tables[t].querySelectorAll('tbody tr');
    var first=trs.length?trs[0]:null;
    if(first&&first.cells.length>=10){ target=tables[t]; break; }
  }
  if(target){
    var rows=target.querySelectorAll('tbody tr');
    for(var r=0;r<rows.length;r++){
      var tds=rows[r].querySelectorAll('td');
      if(tds.length<10) continue;
      var row=[];
      for(var j=0;j<13&&j<tds.length;j++){ row.push((tds[j].textContent||'').replace(/\s+/g,' ').trim()); }
      var joined=row.join('');
      if(joined.replace(/\s/g,'').length===0) continue;
      out.rows.push(row);
    }
  }
  if(out.rows.length===0){
    var none=document.querySelector('.layui-none, .layui-table-empty');
    if(none){
      out.diag=(none.textContent||'').replace(/\s+/g,' ').trim().slice(0,100);
    }else{
      var view=document.querySelector('.layui-table-view');
      out.diag=view?(view.textContent||'').replace(/\s+/g,' ').trim().slice(0,100):'';
    }
  }
  return out;
})()
""".trimIndent()

    /**
     * 成绩第一段：把主页传入的学期 / 考试性质写入本页下拉框（仅当选项中存在）。
     * 数据已在 layui.table.cache 中，无需点击查询——GET 查询会触发导航并丢失登录态。
     */
    fun gradeTriggerJs(term: String?, kind: String?): String = """
(function(){
  var out={triggered:false,clicked:false,skipped:false,term:'',kind:'',err:'',via:'readonly',hasRows:false};
  try{
    var sel=document.querySelector('#xnxqid');
    var sel2=document.querySelector('#ksxz');
    var term='__TERM__', kind='__KIND__';
    out.hasRows=document.querySelectorAll('table tbody tr').length>1;
    function hasOpt(el,v){
      if(!el||!v) return false;
      for(var i=0;i<el.options.length;i++){ if(el.options[i].value===v) return true; }
      return false;
    }
    function setSel(el,v){
      if(!el||!v||!hasOpt(el,v)) return;
      el.value=v;
      try{ el.dispatchEvent(new Event('change',{bubbles:true})); }catch(e){}
      try{ if(el.onchange) el.onchange(); }catch(e){}
    }
    if(!out.hasRows){ setSel(sel,term); setSel(sel2,kind); }
    out.term=sel?sel.value:''; out.kind=sel2?sel2.value:'';
  }catch(e){ out.err=String(e); }
  return out;
})()
""".trimIndent()
        .replace("__TERM__", term ?: "")
        .replace("__KIND__", kind ?: "")

    /** 成绩课程列表：从 layui.table.cache['dataTable'] 取课程字段 + cj0703id，并读取下拉框。 */
    val GRADE_LIST_JS = """
(function(){
  function clean(s){ return (s||'').replace(/\s+/g,' ').trim(); }
  function opts(sel){
    var el=document.querySelector(sel);
    if(!el||!el.options) return [];
    var out=[];
    for(var i=0;i<el.options.length;i++) out.push({v:el.options[i].value,t:clean(el.options[i].textContent)});
    return out;
  }
  var out={items:[],terms:[],selectedTerm:'',kinds:[],selectedKind:'',isLogin:false,error:''};
  var s=document.querySelector('#xnxqid'); out.selectedTerm=s?s.value:'';
  var k=document.querySelector('#ksxz'); out.selectedKind=k?k.value:'';
  out.terms=opts('#xnxqid'); out.kinds=opts('#ksxz');
  out.isLogin=!!(document.getElementById('userAccount')&&document.getElementById('userPassword'))||
              (document.title||'').indexOf('登录')>=0;

  var docs=[{w:window,d:document}];
  var ifs=document.querySelectorAll('iframe');
  for(var i=0;i<ifs.length;i++){
    try{ var cd=ifs[i].contentDocument; if(cd&&cd.body) docs.push({w:ifs[i].contentWindow,d:cd}); }catch(e){}
  }
  for(var d=0;d<docs.length&&!out.items.length;d++){
    var cache=docs[d].w&&docs[d].w.layui&&docs[d].w.layui.table&&docs[d].w.layui.table.cache;
    if(!cache) continue;
    for(var id in cache){
      if(!Object.prototype.hasOwnProperty.call(cache,id)) continue;
      var arr=cache[id];
      if(!arr||!arr.length||typeof arr[0]!=='object') continue;
      var keys=Object.keys(arr[0]);
      if(keys.indexOf('cj0703id')<0) continue;
      for(var r=0;r<arr.length;r++){
        var row=arr[r];
        if(!row||!row.cj0703id) continue;
        out.items.push({
          id:String(row.cj0703id),
          qxmc:String(row.qxmc||row.xqmc||''),
          kch:String(row.kch||''),
          kcmc:String(row.kcmc||''),
          xf:String(row.xf||''),
          zxs:String(row.zxs||''),
          khfs:String(row.khfs||''),
          kcsx:String(row.kcsx||'')
        });
      }
      if(out.items.length) break;
    }
  }
  return out;
})()
""".trimIndent()

    /**
     * 成绩详情抓取：.score-item 为分项，.total-score 为总成绩，.note 为说明。
     * 返回 {items:[字符串], total:字符串, note:字符串, ok:bool}。
     */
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
     * 具备主页特征（person 或主页内容框架）且无表单才算已登录。
     * 不以"标题含教务"判定——登录页标题同样含"教务"。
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

}
