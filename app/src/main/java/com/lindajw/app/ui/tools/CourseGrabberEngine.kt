package com.lindajw.app.ui.tools

/**
 * 抢课引擎：复用教务选课列表与提交接口，所有控制交互通过 __NEFU_GRAB_NATIVE__ 交给原生面板。
 * 仅操作教务自身接口与课程列表行内的加入入口，不注入任何网页控制面板。
 */
internal val COURSE_GRABBER_JS = """
(function(){
  if (window.__NEFU_GRAB_ENGINE__) return;
  window.__NEFU_GRAB_ENGINE__ = true;

  var CATS = [
    { id: 'gg', name: '公选课', list: '/jsxsd/xsxkkc/xsxkGgxxkxk', oper: '/jsxsd/xsxkkc/ggxxkxkOper', sfkvtj: false },
    { id: 'bx', name: '必修', list: '/jsxsd/xsxkkc/xsxkBxxk', oper: '/jsxsd/xsxkkc/bxxkOper', sfkvtj: true },
    { id: 'xx', name: '选修', list: '/jsxsd/xsxkkc/xsxkXxxk', oper: '/jsxsd/xsxkkc/xxxkOper', sfkvtj: true },
    { id: 'yy', name: '英语分级', list: '/jsxsd/xsxkkc/yyfjbxxk', oper: '/jsxsd/xsxkkc/yyfjbxxkOper', sfkvtj: true },
    { id: 'kf', name: '个性化', list: '/jsxsd/xsxkkc/xsxkkfxk', oper: '/jsxsd/xsxkkc/kxxkOper', sfkvtj: true }
  ];
  var MAX_FAIL_ROUNDS = 5;
  var LS_BODY = 'sEcho=1&iColumns=13&sColumns=&iDisplayStart=0&iDisplayLength=800' +
    '&mDataProp_0=wkstr&mDataProp_1=szkcflmc&mDataProp_2=kch&mDataProp_3=kcmc&mDataProp_4=xf' +
    '&mDataProp_5=skls&mDataProp_6=sksj&mDataProp_7=skdd&mDataProp_8=xkrs&mDataProp_9=syrs' +
    '&mDataProp_10=ctsm&mDataProp_11=xqmc&mDataProp_12=czOper' +
    '&iSortCol_0=0&sSortDir_0=asc&iSortingCols=1&bSortable_0=false';
  var LS_QUERY = '?kcxx=&skls=&skxq=&skjc=&endJc=&sfym=false&sfct=false&szjylb=&sfxx=false&skfs=&kctype=&wlkc=';

  var CFG = { ta: '', cats: {}, interval: 2000, lead: 800, stopOnDone: true, conflict: false, notify: false };
  var S = {
    running: false, round: 0, failRounds: 0, busy: false,
    targets: [], doneCodes: {}, timerId: null, nextAt: 0,
    interval: 2000, lead: 800, armedAt: null, timerTick: null,
    flashUntil: 0, logs: [], logSeq: 0, adds: [], notices: []
  };

  function now(){
    var d = new Date(), p = function(n){ return (n < 10 ? '0' : '') + n; };
    return p(d.getHours()) + ':' + p(d.getMinutes()) + ':' + p(d.getSeconds());
  }
  function log(msg, type){
    S.logSeq++;
    S.logs.push({ seq: S.logSeq, time: now(), type: type || 'info', text: msg });
    while (S.logs.length > 200) S.logs.shift();
  }
  function flashStatus(){ S.flashUntil = Date.now() + 2500; }
  function notify(title, body){
    if (!CFG.notify) return;
    S.notices.push({ title: title, body: body });
  }
  function fetchX(url, opt, timeoutMs){
    var ctrl = typeof AbortController !== 'undefined' ? new AbortController() : null;
    var t = setTimeout(function(){ if (ctrl) ctrl.abort(); }, timeoutMs || 9000);
    opt = opt || {}; opt.credentials = 'same-origin';
    if (ctrl) opt.signal = ctrl.signal;
    return fetch(url, opt)
      .then(function(r){ clearTimeout(t); return r.text(); })
      .catch(function(e){ clearTimeout(t); throw e; });
  }
  function tryJson(text){ try { return JSON.parse(text); } catch (e) { return null; } }

  function parseTargets(text){
    var list = [], seen = {};
    (text || '').split('\n').forEach(function(line){
      var s = line.trim();
      if (!s || s[0] === '#') return;
      var parts = s.split('|');
      var code = (parts[0] || '').trim().toUpperCase();
      var teacher = (parts[1] || '').trim();
      if (!code || seen[code + '|' + teacher]) return;
      seen[code + '|' + teacher] = 1;
      var old = null;
      for (var i = 0; i < S.targets.length; i++) {
        if (S.targets[i].code === code && S.targets[i].teacher === teacher) { old = S.targets[i]; break; }
      }
      list.push(old || { code: code, teacher: teacher, done: !!S.doneCodes[code], announced: false });
    });
    return list;
  }
  function syncTargets(){ S.targets = parseTargets(CFG.ta); }

  function respHint(text){
    var s = String(text);
    if (/<title>\s*登录\s*<\/title>/i.test(s) || /loginDiv|请先登录|重新登录/.test(s)) {
      return '选课未开放或登录已失效（返回登录页）';
    }
    var plain = s.replace(/<style[\s\S]*?<\/style>/gi, ' ')
      .replace(/<script[\s\S]*?<\/script>/gi, ' ')
      .replace(/<[^>]*>/g, ' ').replace(/\s+/g, ' ').trim();
    var m = plain.match(/[^ ]*(?:未开放|不在选课|不在时间)[^ ]*/);
    return (m ? m[0] : plain).slice(0, 50) || '返回异常';
  }
  function fetchCat(cat){
    return fetchX(cat.list + LS_QUERY, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: LS_BODY
    }).then(function(text){
      var j = tryJson(text);
      if (!j || !j.aaData) throw new Error(respHint(text));
      return j.aaData;
    });
  }
  function matchRows(rows, t){
    return rows.filter(function(r){
      return r && r.kch && String(r.kch).trim().toUpperCase() === t.code &&
        (!t.teacher || String(r.skls || '').toUpperCase().includes(t.teacher.toUpperCase()));
    });
  }
  function submitCourse(cat, row){
    var cfbs = (row.cfbs == null || row.cfbs === '') ? 'null' : row.cfbs;
    var url = cat.oper + '?kcid=' + encodeURIComponent(row.jx02id) + '&cfbs=' + encodeURIComponent(cfbs);
    var body = 'jx0404id=' + encodeURIComponent(row.jx0404id) +
      '&xkzy=&trjf=&sfsyjc=' + (cat.sfkvtj ? '&sfkvtj=' : '');
    return fetchX(url, {
      method: 'POST',
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      body: body
    }).then(function(text){
      return tryJson(text) || { success: false, message: '返回非JSON: ' + String(text).slice(0, 80) };
    });
  }

  function enabledCats(){
    return CATS.filter(function(c){ return !!CFG.cats[c.id]; });
  }
  async function runRound(){
    if (S.busy || !S.running) return;
    S.busy = true;
    var t0 = Date.now();
    try {
      S.round++;
      var cats = enabledCats();
      cats.forEach(function(c){ c._seen = {}; });
      var results = await Promise.all(cats.map(function(c){
        return fetchCat(c).then(function(rows){ return { cat: c, rows: rows, ok: true }; })
          .catch(function(e){ return { cat: c, rows: [], ok: false, err: e.message }; });
      }));
      var okCount = results.filter(function(r){ return r.ok; }).length;
      if (okCount === 0) {
        S.failRounds++;
        var errs = results.filter(function(r){ return !r.ok; });
        var uniq = [];
        errs.forEach(function(r){ if (uniq.indexOf(r.err) < 0) uniq.push(r.err); });
        var reason = uniq.length === 1 ? uniq[0] : uniq.slice(0, 3).join('；');
        log('查询失败（连续 ' + S.failRounds + '/' + MAX_FAIL_ROUNDS + '）→ ' + reason, 'err');
        if (S.failRounds >= MAX_FAIL_ROUNDS) {
          log('连续多轮查询失败，疑似登录已失效，自动停止。请重新登录后再试', 'err');
          stopLoop(false);
          return;
        }
      } else {
        S.failRounds = 0;
        results.filter(function(r){ return !r.ok; }).forEach(function(r){
          log(r.cat.name + ' 查询失败: ' + r.err, 'err');
        });
      }

      var submits = [];
      for (var ri = 0; ri < results.length; ri++) {
        var res = results[ri];
        for (var ti = 0; ti < S.targets.length; ti++) {
          var t = S.targets[ti];
          if (t.done) continue;
          var hits = matchRows(res.rows, t);
          if (!hits.length) continue;
          var row = hits[0];
          if (res.cat._seen[row.jx0404id]) continue;
          res.cat._seen[row.jx0404id] = 1;
          t.matched = { cat: res.cat, row: row };
          if (String(row.xkzt) === '9') {
            t.done = true;
            S.doneCodes[t.code] = true;
            log('✅ [' + t.code + (t.teacher ? '|' + t.teacher : '') + '] 已在选课结果中（' + row.kcmc + '）', 'ok');
          } else {
            if (!t.announced) {
              t.announced = true;
              log('🎯 [' + t.code + (t.teacher ? '|' + t.teacher : '') + '] 匹配 ' + res.cat.name + '：' + row.kcmc + ' / ' + (row.skls || '无教师') + ' / 剩余 ' + row.syrs + (row.ctsm ? ' / ⚠' + row.ctsm : ''), 'info');
            }
            submits.push({ t: t, cat: res.cat, row: row });
          }
        }
      }
      if (S.round === 1) {
        S.targets.forEach(function(t){
          if (!t.done && !t.matched) log('未找到 [' + t.code + (t.teacher ? '|' + t.teacher : '') + ']，检查编码/教师名或类别勾选', 'warn');
        });
      }

      for (var si = 0; si < submits.length; si++) {
        if (!S.running) break;
        var item = submits[si], target = item.t, cat = item.cat, row = item.row;
        if (row.ctsm && !CFG.conflict) {
          target.lastMsg = '冲突跳过';
          log('⚠ [' + target.code + '] ' + row.ctsm + '，跳过（开启「允许冲突」可强制提交）', 'warn');
          continue;
        }
        try {
          var rev = await submitCourse(cat, row);
          target.lastMsg = rev.message || (rev.success ? '成功' : '失败');
          if (rev.success) {
            target.done = true;
            S.doneCodes[target.code] = true;
            var extra = rev.message && rev.message.indexOf('还有') !== -1 ? '（存在多个教学班，如需指定班级请到页面确认）' : '';
            log('🎉 选课成功 [' + target.code + (target.teacher ? '|' + target.teacher : '') + '] ' + row.kcmc + ' / ' + (row.skls || '无教师') + ' ' + (rev.message || '') + extra, 'ok');
            notify('抢课成功', row.kcmc + ' ' + (row.skls || '') + ' ' + (rev.message || ''));
            flashStatus();
            S.targets.forEach(function(o){ if (o.code === target.code) o.done = true; });
          } else {
            log('✗ [' + target.code + (target.teacher ? '|' + target.teacher : '') + '] ' + (rev.message || '失败（' + JSON.stringify(rev).slice(0, 100) + '）'), 'err');
          }
        } catch (e) {
          target.lastMsg = '请求异常';
          log('✗ [' + target.code + '] 请求异常: ' + e.message, 'err');
        }
      }

      var left = S.targets.filter(function(t){ return !t.done; }).length;
      log('第' + S.round + '轮完成，提交 ' + submits.length + ' 次，剩余 ' + left + ' 门，耗时 ' + (Date.now() - t0) + 'ms');
      if (left === 0 && S.targets.length > 0 && CFG.stopOnDone) {
        log('全部目标已选完，自动停止', 'ok');
        stopLoop(false);
      }
    } catch (e) {
      log('本轮异常: ' + e.message, 'err');
    } finally {
      S.busy = false;
      if (S.running) scheduleNext();
    }
  }

  function scheduleNext(){
    clearTimeout(S.timerId);
    var base = Math.max(800, CFG.interval || 2000);
    var delay = base + Math.floor(base * Math.random() * 0.15);
    S.nextAt = Date.now() + delay;
    S.timerId = setTimeout(runRound, delay);
  }
  function startLoop(){
    syncTargets();
    if (!S.targets.length) { log('请先在名单中录入课程（编码 或 编码|教师）', 'warn'); return; }
    if (!enabledCats().length) { log('请至少勾选一个扫描类别', 'warn'); return; }
    if (S.targets.every(function(t){ return t.done; })) { log('名单中的课程均已选中，无需抢课', 'warn'); return; }
    if (S.running) return;
    S.running = true;
    S.failRounds = 0;
    log('▶ 开始抢课：' + S.targets.filter(function(t){ return !t.done; }).length + ' 门目标，间隔 ' + CFG.interval + 'ms', 'ok');
    runRound();
  }
  function stopLoop(byUser){
    var wasActive = S.running || S.armedAt;
    S.running = false;
    clearTimeout(S.timerId);
    S.nextAt = 0;
    cancelAt(true);
    if (!wasActive) return;
    log(byUser === false ? '■ 已自动停止' : '■ 已手动停止', 'warn');
  }
  function armAt(timeStr){
    var m = /^(\d{1,2}):(\d{2})(?::(\d{2}))?$/.exec((timeStr || '').trim());
    if (!m) { log('定时格式应为 HH:MM 或 HH:MM:SS，如 13:00:00', 'warn'); return false; }
    var t = new Date();
    t.setHours(+m[1], +m[2], m[3] ? +m[3] : 0, 0);
    if (t.getTime() < Date.now() - 60000) t.setDate(t.getDate() + 1);
    S.armedAt = t.getTime();
    S.lead = Math.max(0, CFG.lead || 0);
    clearTimeout(S.timerTick);
    S.timerTick = setInterval(function(){
      var left = S.armedAt - Date.now();
      if (left <= 0) {
        clearInterval(S.timerTick); S.timerTick = null;
        log('⏰ 到点开抢！', 'ok');
        startLoop();
      } else if (left <= S.lead && !S.running) {
        clearInterval(S.timerTick); S.timerTick = null;
        log('⏰ 进入提前量（' + S.lead + 'ms），开始预热轮询', 'ok');
        startLoop();
      }
    }, 250);
    log('⏰ 已定时 ' + timeStr.trim() + '（提前量 ' + S.lead + 'ms），请保持应用在前台', 'ok');
    return true;
  }
  function cancelAt(silent){
    clearTimeout(S.timerTick);
    S.timerTick = null;
    S.armedAt = null;
    if (!silent) log('已取消定时', 'warn');
  }

  function bindRowButtons(doc){
    try {
      var table = doc.getElementById('dataView');
      if (!table) return;
      var head = table.querySelector('thead tr');
      if (!head) return;
      var ths = head.querySelectorAll('th');
      var iCode = -1, iTea = -1;
      for (var i = 0; i < ths.length; i++) {
        var h = ths[i].textContent.trim();
        if (h === '课程编号') iCode = i;
        if (h === '上课教师') iTea = i;
      }
      if (iCode < 0) return;
      table.querySelectorAll('tbody tr').forEach(function(tr){
        if (tr.__ngBound) return;
        var tds = tr.querySelectorAll('td');
        if (!tds.length || tds.length <= iCode) return;
        var code = tds[iCode].textContent.trim().toUpperCase();
        if (!/^B[0-9A-Z]{6,}$/.test(code)) return;
        tr.__ngBound = true;
        var tea = iTea >= 0 && tds[iTea] ? tds[iTea].textContent.trim().split(',')[0] : '';
        var line = code + (tea ? '|' + tea : '');
        var a = doc.createElement('a');
        a.href = 'javascript:void(0)';
        a.style.cssText = 'color:#facc15;cursor:pointer;margin-left:4px;white-space:nowrap;';
        a.textContent = '⚡加入';
        a.title = '加入抢课名单: ' + line;
        a.onclick = function(ev){
          ev.preventDefault();
          if (CFG.ta.indexOf(line) === -1) {
            S.adds.push(line);
            log('已加入: ' + line, 'ok');
          } else {
            log('已在名单中: ' + line, 'warn');
          }
        };
        tds[tds.length - 1].appendChild(a);
      });
    } catch (e) {}
  }
  function scanFrames(doc){
    bindRowButtons(doc);
    doc.querySelectorAll('iframe').forEach(function(f){
      try { if (f.contentDocument) scanFrames(f.contentDocument); } catch (e) {}
    });
  }

  window.__NEFU_GRAB_NATIVE__ = {
    applyConfig: function(json){
      try {
        var c = typeof json === 'string' ? JSON.parse(json) : json;
        CFG.ta = String(c.ta || '');
        CFG.cats = c.cats || {};
        CFG.interval = Math.max(800, Number(c.interval) || 2000);
        CFG.lead = Math.max(0, Number(c.lead) || 0);
        CFG.stopOnDone = !!c.stopOnDone;
        CFG.conflict = !!c.conflict;
        CFG.notify = !!c.notify;
        S.interval = CFG.interval;
        S.lead = CFG.lead;
        syncTargets();
      } catch (e) {}
    },
    start: startLoop,
    stop: function(){ stopLoop(true); },
    arm: armAt,
    cancelArm: function(){ cancelAt(false); },
    clearLog: function(){ S.logs = []; },
    consumeAdds: function(){ var a = S.adds; S.adds = []; return a; },
    consumeNotices: function(){ var n = S.notices; S.notices = []; return n; },
    snapshot: function(since){
      var from = Number(since) || 0;
      var logs = [];
      for (var i = 0; i < S.logs.length; i++) {
        if (S.logs[i].seq > from) logs.push(S.logs[i]);
      }
      return JSON.stringify({
        state: {
          running: S.running, round: S.round, busy: S.busy, failRounds: S.failRounds,
          nextAt: S.nextAt || 0, armedAt: S.armedAt || 0, flashUntil: S.flashUntil || 0,
          interval: CFG.interval, lead: CFG.lead,
          targets: S.targets.map(function(t){
            return { code: t.code, teacher: t.teacher, done: !!t.done, lastMsg: t.lastMsg || '' };
          })
        },
        logs: logs,
        seq: S.logSeq,
        adds: S.adds,
        notices: S.notices
      });
    }
  };

  setInterval(function(){ scanFrames(document); }, 1500);
  log('⚡ 抢课引擎已加载，可在原生面板中编辑名单并启动。', 'ok');
})()
""".trimIndent()
