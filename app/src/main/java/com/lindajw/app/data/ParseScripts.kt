package com.lindajw.app.data


/**
 * 注入 WebView 执行的只读解析脚本，依据教务页面 DOM 结构提取数据。
 * - 课表：table.qz-weeklyTable，课程项位于 ul[name=kbdataUl] > li.courselists-item，
 *   详情 span 文本格式为 "老师:xx;时间:6-11周[1-2节];地点:xx"。
 * - 考试：含 thead 的结果表格 + #xnxqid / #xqlb 两个下拉。
 */
object ParseScripts {

    /** 将筛选值转义为 JS 单引号字符串字面量。 */
    private fun jsQuote(value: String): String = value.replace("\\", "\\\\").replace("'", "\\'")

    /**
     * 生成 layui 表单查询脚本：表单就绪后填入筛选值，并点击页面自带查询按钮。
     * @param values 表单字段名到取值的映射
     * @param fallbackSetters 无 layui.form 时的 DOM 赋值语句
     * @param buttonFilter 查询按钮的 lay-filter 值
     * @param readyJs 基于局部变量 c（layui.table.cache）与 ready 的就绪判断语句
     */
    private fun layuiQueryJs(
        values: Map<String, String>,
        fallbackSetters: String,
        buttonFilter: String,
        readyJs: String
    ): String {
        val fields = values.entries.joinToString(", ") { (k, v) -> "$k:'${jsQuote(v)}'" }
        return """
(function(){
  var tries=0;
  function later(){ if(tries++<80) setTimeout(wait,150); else finish(false); }
  function submit(){
    try{
      if(window.layui&&window.layui.form){
        window.layui.form.val('search',{$fields});
        window.layui.form.render('select','search');
      }else{
        $fallbackSetters
      }
      var btn=document.querySelector('button[lay-filter="$buttonFilter"]');
      if(!btn){ later(); return; }
      btn.click();
    }catch(e){ later(); }
  }
  function wait(){
    var c=window.layui&&window.layui.table&&window.layui.table.cache;
    var ready=false;
    $readyJs
    if((ready&&window.layui&&window.layui.form)||tries++>40){ submit(); return; }
    setTimeout(wait,100);
  }
  wait();
})()
""".trimIndent()
    }

    /**
     * 分页采集器：安装 XHR 钩子后复用页面自身分页控件逐页读取，合并所有页数据。
     * 不依赖服务端单页 limit 上限，也不构造查询请求；用 complete 区分采满与提前放弃，
     * 供 Kotlin 侧避免用残缺结果覆盖已有完整缓存。
     * @param config 采集配置 JSON：urlKey、tableId/idKey、cols/minCols、noQuery
     * @param queryJs 触发首页查询的脚本片段，在钩子安装后执行
     */
    private fun paginationCollectorJs(config: String, queryJs: String): String = """
(function(){
  var cfg=__CONFIG__;
  var MAX_PAGES=60;
  var state={done:false,complete:false,aborted:false,rows:[],cacheRows:[],domRows:[],count:0,stats:null,responses:0,
             seen:{},seenCache:{},seenDom:{},lastClick:0,guard:null,tableId:'',pages:0};
  window.__qz=state;
  function resolveTableId(){
    if(cfg.tableId) return cfg.tableId;
    try{
      var c=window.layui&&window.layui.table&&window.layui.table.cache;
      if(c){ for(var id in c){ var a=c[id];
        if(a&&a.length&&typeof a[0]==='object'&&(!cfg.idKey||(cfg.idKey in a[0]))) return id;
      } }
    }catch(e){}
    var vs=document.querySelectorAll('.layui-table-view[lay-id]');
    return vs.length?vs[0].getAttribute('lay-id'):'';
  }
  state.tableId=resolveTableId();
  function readCount(){
    var v=document.querySelector('.layui-laypage-count');
    if(v){ var m=(v.textContent||'').match(/(\d+)/); if(m) return parseInt(m[1],10); }
    return 0;
  }
  function nextBtn(){
    var sel=state.tableId?'.layui-table-view[lay-id="'+state.tableId+'"] .layui-laypage-next:not(.layui-disabled)':'';
    var b=sel?document.querySelector(sel):null;
    return b||document.querySelector('.layui-laypage-next:not(.layui-disabled)');
  }
  function mergeRows(arr,seen,out){
    if(!arr||!arr.length) return 0;
    var added=0;
    for(var i=0;i<arr.length;i++){
      var r=arr[i]; if(!r) continue;
      var k=JSON.stringify(r);
      if(!seen[k]){ seen[k]=1; out.push(r); added++; }
    }
    return added;
  }
  function captureCache(){
    try{
      var c=window.layui&&window.layui.table&&window.layui.table.cache;
      if(!c) return;
      var arr=c[state.tableId];
      if(!arr&&cfg.idKey){
        for(var id in c){ var a=c[id];
          if(a&&a.length&&typeof a[0]==='object'&&(cfg.idKey in a[0])){ arr=a; state.tableId=id; break; }
        }
      }
      mergeRows(arr,state.seenCache,state.cacheRows);
    }catch(e){}
  }
  function captureDom(){
    if(!cfg.cols) return;
    var view=state.tableId?document.querySelector('.layui-table-view[lay-id="'+state.tableId+'"]'):null;
    view=view||document.querySelector('.layui-table-view');
    if(!view) return;
    var body=view.querySelector('.layui-table-body.layui-table-main')||view.querySelector('.layui-table-body');
    if(!body) return;
    var trs=body.querySelectorAll('tbody tr');
    for(var r=0;r<trs.length;r++){
      var tds=trs[r].querySelectorAll('td');
      if(tds.length<(cfg.minCols||cfg.cols)) continue;
      var cells=[];
      for(var j=0;j<cfg.cols&&j<tds.length;j++) cells.push((tds[j].textContent||'').replace(/\s+/g,' ').trim());
      var k=cells.join(String.fromCharCode(1));
      if(!state.seenDom[k]){ state.seenDom[k]=1; state.domRows.push(cells); }
    }
  }
  function finish(ok){
    if(state.done) return;
    state.done=true;
    state.complete=!!ok;
    state.aborted=!state.complete;
    if(state.guard) clearTimeout(state.guard);
  }
  function collectPage(){
    state.pages++;
    captureCache(); captureDom();
    if(!state.count) state.count=readCount();
    advance();
  }
  function advance(){
    if(state.done) return;
    var total=state.count||readCount();
    var got=cfg.cols ? state.domRows.length : Math.max(state.rows.length,state.cacheRows.length,state.domRows.length);
    if(total>0&&got>=total){ finish(true); return; }
    if(state.responses>=MAX_PAGES){ finish(false); return; }
    var b=nextBtn();
    if(!b){ finish(got>0&&(total<=0||got>=total)); return; }
    var now=Date.now();
    if(now-state.lastClick<180){ setTimeout(advance,120); return; }
    state.lastClick=now;
    if(state.guard) clearTimeout(state.guard);
    state.guard=setTimeout(function(){ finish(false); },6000);
    b.click();
  }
  function hookXhr(){
    var oo=XMLHttpRequest.prototype.open, os=XMLHttpRequest.prototype.send;
    XMLHttpRequest.prototype.open=function(m,u){ this.__qzUrl=String(u||''); return oo.apply(this,arguments); };
    XMLHttpRequest.prototype.send=function(){
      var x=this;
      x.addEventListener('load',function(){
        if(x.__qzUrl.indexOf(cfg.urlKey)<0) return;
        var d=null;
        try{ d=JSON.parse(x.responseText); }catch(e){ return; }
        if(!d||typeof d!=='object') return;
        state.responses++;
        var arr=Array.isArray(d)?d:(Array.isArray(d.data)?d.data:null);
        if(arr&&cfg.idKey&&arr.length&&typeof arr[0]==='object'&&!(cfg.idKey in arr[0])) return;
        if(arr) mergeRows(arr,state.seen,state.rows);
        if(d.count!=null&&!isNaN(Number(d.count))) state.count=Math.max(state.count,Number(d.count));
        if(!state.count) state.count=readCount();
        if(d.pjxfjd!=null||d.jqpjf!=null||!state.stats) state.stats=d;
        if(state.guard) clearTimeout(state.guard);
        setTimeout(collectPage,200);
      });
      return os.apply(this,arguments);
    };
  }
  hookXhr();
  try{
    __QUERY__
    if(cfg.noQuery) setTimeout(collectPage,200);
  }catch(e){ finish(false); }
})()
""".trimIndent()
        .replace("__CONFIG__", config)
        .replace("__QUERY__", queryJs)

    /** 分页采集结束探针：全部页采满或提前放弃后返回 true，供第二段读取已采数据。 */
    val PAGINATION_READY_JS = """
(function(){ return (window.__qz && window.__qz.done === true) ? 'true' : 'false'; })()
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

    /** 考试第一段：调用页面自带的 reloadTable 触发查询，并逐页采集全部结果。 */
    fun examTriggerJs(term: String?, category: String?): String {
        val query = """
(function(){
  var tries=0;
  function later(){ if(tries++<40) setTimeout(start,150); else finish(false); }
  function start(){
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
    if(!window.reloadTable||!sel){ later(); return; }
    try{
      window.reloadTable({tableId:'dataTable',searchId:'dataSearch',url:'/jsxsd/xsks/xsksap_list',curr:1,params:{xnxqid:term,xqlb:cat}});
    }catch(e){ later(); }
  }
  start();
})()
""".trimIndent()
            .replace("__TERM__", term ?: "")
            .replace("__CAT__", category ?: "")
        return paginationCollectorJs("{urlKey:'xsksap_list',tableId:'dataTable',cols:13,minCols:10}", query)
    }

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
  var qz=window.__qz;
  if(qz){ out.complete=!!qz.complete; out.pages=qz.pages; out.total=qz.count; }
  if(qz&&qz.domRows&&qz.domRows.length){
    out.rows=qz.domRows.slice();
  }else if(target){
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
     * 不主动触发 GET 查询（会导航并丢失登录态），仅通过分页控件逐页读取已有结果。
     */
    fun gradeTriggerJs(term: String?, kind: String?): String {
        val query = """
(function(){
  var sel=document.querySelector('#xnxqid');
  var sel2=document.querySelector('#ksxz');
  var term='__TERM__', kind='__KIND__';
  var hasRows=document.querySelectorAll('table tbody tr').length>1;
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
  if(!hasRows){ setSel(sel,term); setSel(sel2,kind); }
})()
""".trimIndent()
            .replace("__TERM__", term ?: "")
            .replace("__KIND__", kind ?: "")
        return paginationCollectorJs("{urlKey:'',idKey:'cj0703id',noQuery:true}", query)
    }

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

  function pushItems(arr){
    if(!arr||!arr.length||typeof arr[0]!=='object') return;
    var keys=Object.keys(arr[0]);
    if(keys.indexOf('cj0703id')<0) return;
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
  }
  var qz=window.__qz;
  if(qz){ out.complete=!!qz.complete; out.pages=qz.pages; out.total=qz.count; }
  if(qz&&qz.cacheRows&&qz.cacheRows.length){
    pushItems(qz.cacheRows);
  }else{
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
        pushItems(cache[id]);
        if(out.items.length) break;
      }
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

    /**
     * 课程成绩查询（cjcx_frm）：设置六个筛选条件并触发页面自身查询，逐页采集全部 cjcx_list 响应。
     */
    fun courseScoreTriggerJs(f: com.lindajw.app.model.CourseScoreFilters): String {
        fun q(v: String) = jsQuote(v)
        val query = layuiQueryJs(
            values = linkedMapOf(
                "zytype" to f.zytype, "kksj" to f.kksj, "kcxz" to f.kcxz,
                "kcsx" to f.kcsx, "xsfs" to f.xsfs, "kcmc" to f.kcmc
            ),
            fallbackSetters = """
function setSel(s,v){ var e=document.querySelector(s); if(e) e.value=v; }
setSel('#zytype','${q(f.zytype)}'); setSel('#kksj','${q(f.kksj)}');
setSel('#kcxz','${q(f.kcxz)}'); setSel('#kcsx','${q(f.kcsx)}'); setSel('#xsfs','${q(f.xsfs)}');
var kc=document.querySelector('#kcmc'); if(kc) kc.value='${q(f.kcmc)}';
""".trimIndent(),
            buttonFilter = "formSearch",
            readyJs = """
if(c){ for(var id in c){ var a=c[id]; if(a&&a.length&&a[0]&&('kc_mc' in a[0])){ ready=true; break; } } }
""".trimIndent()
        )
        return paginationCollectorJs("{urlKey:'cjcx_list',tableId:'cjcx_table'}", query)
    }

    /**
     * 课程成绩数据提取：优先取捕获的 cjcx_list 响应 JSON，回退 layui 缓存；
     * 包含六个下拉选项、15 列、四项统计（含专业排名）和每行详情标识。
     */
    val COURSE_SCORE_LIST_JS = """
(function(){
  function clean(s){ return (s==null?'':String(s)).replace(/\s+/g,' ').trim(); }
  function opts(sel){
    var el=document.querySelector(sel); if(!el||!el.options) return [];
    var out=[];
    for(var i=0;i<el.options.length;i++) out.push({v:el.options[i].value,t:clean(el.options[i].textContent)});
    return out;
  }
  var out={zytypes:[],terms:[],kcxzs:[],kcsxs:[],xsfs:[],headers:[],rows:[],refs:[],stats:{},isLogin:false,error:''};
  out.zytypes=opts('#zytype'); out.terms=opts('#kksj'); out.kcxzs=opts('#kcxz');
  out.kcsxs=opts('#kcsx'); out.xsfs=opts('#xsfs');
  out.isLogin=!!(document.getElementById('userAccount')&&document.getElementById('userPassword'))||
              (document.title||'').indexOf('登录')>=0;

  function statVal(sel){
    var el=document.querySelector(sel); if(!el) return {v:'',r:''};
    var pm=el.querySelector('.pm'); if(pm) pm.parentNode.removeChild(pm);
    var r=pm?clean(pm.textContent).replace(/[（）()]/g,''):'';
    return {v:clean(el.textContent),r:r};
  }
  var p=statVal('#pjxfjd'), j=statVal('#jqpjf'), b=statVal('#bxjqpjf'), s=statVal('#sspjf');
  var qz=window.__qz;
  if(qz){ out.complete=!!qz.complete; out.pages=qz.pages; out.total=qz.count; }
  var d=(qz&&qz.stats)||{};
  var st=(d&&typeof d==='object')?d:{};
  function pick(a,b){ return a!=null&&a!==''?clean(a):b; }
  out.stats={
    pjxfjd:pick(st.pjxfjd,p.v), jqpjf:pick(st.jqpjf,j.v), jqpjfpm:pick(st.jqpjfpm,j.r),
    bxjqpjf:pick(st.bxjqpjf,b.v), bxjqpjfpm:pick(st.bxjqpjfpm,b.r), sspjf:pick(st.sspjf,s.v)
  };

  var keys=['xnxqid','kch','kc_mc','ksdw','zcjstr','cjbs','xf','zxs','jd','bcxq','ksfs','ksxz','kcsx','kcxzmc','txklb'];
  out.headers=['开课学期','课程编号','课程名称','开课单位','成绩','成绩标识','学分','总学时','绩点','补重学期','考核方式','考试性质','课程属性','课程性质','通选课类别'];

  var arr=(qz&&qz.rows&&qz.rows.length)?qz.rows:((d&&Array.isArray(d.data)&&d.data.length)?d.data:null);
  if(!arr){
    try{
      var c=window.layui&&window.layui.table&&window.layui.table.cache;
      if(c){ for(var id in c){
        var a=c[id];
        if(a&&a.length&&typeof a[0]==='object'&&('kc_mc' in a[0])){ arr=a; break; }
      } }
    }catch(e){}
  }
  if(!arr||!arr.length){
    out.error=(st.code!=null&&st.code!=0&&st.msg)?clean(st.msg):'暂无成绩记录';
    return out;
  }
  for(var i=0;i<arr.length;i++){
    var row=arr[i]; if(!row) continue;
    var cells=[];
    for(var k=0;k<keys.length;k++) cells.push(clean(row[keys[k]]));
    out.rows.push(cells);
    out.refs.push({
      xs0101id:String(row.xs0101id||''), jx0404id:String(row.jx0404id||''),
      cj0708id:String(row.cj0708id||''), zcj:String(row.zcj||'')
    });
  }
  return out;
})()
""".trimIndent()

    /**
     * 培养方案（pyfa_query）：设置筛选条件并触发页面自身查询，逐页采集全部分页数据。
     */
    fun trainingPlanInitJs(f: com.lindajw.app.model.TrainingPlanFilters): String {
        fun q(v: String) = jsQuote(v)
        val query = layuiQueryJs(
            values = linkedMapOf("kkxq" to f.kkxq, "kcxx" to f.kcxx),
            fallbackSetters = """
var sel=document.querySelector('#kkxq'); if(sel) sel.value='${q(f.kkxq)}';
var inp=document.querySelector('#kcxx'); if(inp) inp.value='${q(f.kcxx)}';
""".trimIndent(),
            buttonFilter = "formDemo",
            readyJs = "ready=!!(c&&c['dataTable']);"
        )
        return paginationCollectorJs("{urlKey:'pyfa_query',tableId:'dataTable'}", query)
    }

    /** 培养方案数据提取：优先取捕获的全量响应，失败回退 layui 当前页缓存。 */
    val TRAINING_PLAN_COLLECT_JS = """
(function(){
  function clean(s){ return (s==null?'':String(s)).replace(/\s+/g,' ').trim(); }
  var out={terms:[],headers:[],rows:[],totalCredits:0,totalHours:0,error:'',isLogin:false};
  var sel=document.querySelector('#kkxq');
  if(sel&&sel.options){
    for(var i=0;i<sel.options.length;i++){
      var v=clean(sel.options[i].value), t=clean(sel.options[i].textContent);
      if(v&&t) out.terms.push({v:v,t:t});
    }
  }
  out.isLogin=!!(document.getElementById('userAccount')&&document.getElementById('userPassword'))||
              (document.title||'').indexOf('登录')>=0;
  var qz=window.__qz;
  if(qz){ out.complete=!!qz.complete; out.pages=qz.pages; out.total=qz.count; }
  var d=(qz&&qz.stats)||{};
  var arr=null;
  if(qz&&qz.rows&&qz.rows.length) arr=qz.rows;
  else if(d&&d.data&&d.data.length) arr=d.data;
  else if(d&&Array.isArray(d)&&d.length) arr=d;
  if(!arr){
    try{
      var c=window.layui&&window.layui.table&&window.layui.table.cache;
      if(c&&c['dataTable']&&c['dataTable'].length) arr=c['dataTable'];
    }catch(e){}
  }
  if(!arr||!arr.length){
    out.error=(d&&d.msg)?clean(d.msg):'暂无培养方案课程';
    return out;
  }
  out.headers=['开课学期','课程编号','课程名称','开课单位','学分','总学时','考核方式','课程性质','课程属性','考试'];
  var keys=['kkxq','kch','kc_mc','yx_mc','xf','zxs','khlb_mc','kcxz_mc','kclb_mc','sfks'];
  for(var i=0;i<arr.length;i++){
    var r=arr[i]; if(!r) continue;
    var cells=[];
    for(var k=0;k<keys.length;k++) cells.push(clean(r[keys[k]]));
    out.rows.push(cells);
    var xf=parseFloat(r.xf), zxs=parseInt(r.zxs,10);
    if(!isNaN(xf)) out.totalCredits+=xf;
    if(!isNaN(zxs)) out.totalHours+=zxs;
  }
  out.totalCredits=Math.round(out.totalCredits*10)/10;
  return out;
})()
""".trimIndent()

}
