package com.lindajw.app.data

import org.json.JSONObject

/** 登录页探测结果：教务登录表单、WebVPN 统一身份认证表单与已登录状态。 */
data class LoginPageState(
    val jwxtFormReady: Boolean,
    val portalFormReady: Boolean,
    val portalError: String,
    val jwxtError: String,
    val loggedIn: Boolean,
    val url: String,
    val title: String,
    val pageReady: Boolean
)

/** 登录相关只读探测与表单填写脚本，供自动登录与手动登录页共用。 */
object LoginScripts {

    /**
     * 同时识别三种页面：教务登录页（#userAccount/#userPassword）、
     * WebVPN 统一身份认证页（#pwdFromId 及其加密所需节点）与已登录主页。
     */
    val PROBE_JS = """
(function(){
  function el(id){ return document.getElementById(id); }
  function txt(id){
    var e=el(id);
    return e ? String(e.innerText||e.textContent||'').replace(/\s+/g,' ').trim() : '';
  }
  var jwAcc=el('userAccount'), jwPwd=el('userPassword');
  var jwForm=!!(jwAcc&&jwPwd);
  var jwSubmitOk=(typeof window.submitForm1==='function')||!!el('dl');
  var jwReady=jwForm&&jwSubmitOk;
  var jwErr='';
  if(jwForm){
    var m=txt('showMsg');
    if(m && m!=='请先登录系统'){ jwErr=m; }
  }
  var casForm=el('pwdFromId')||el('loginFromId');
  var casAcc=casForm?(casForm.querySelector('#username')||casForm.querySelector('input[name=username]')):null;
  var casPwd=casForm?(casForm.querySelector('#password')||casForm.querySelector('input[name=passwordText]')):null;
  var casSalt=casForm?casForm.querySelector('#pwdEncryptSalt'):null;
  if(!casSalt){ casSalt=el('pwdEncryptSalt'); }
  var casHidden=casForm?casForm.querySelector('#saltPassword'):null;
  if(!casHidden){ casHidden=el('saltPassword'); }
  var casReady=!!(casForm&&casAcc&&casPwd&&casSalt&&casHidden&&typeof window.encryptPassword==='function');
  var casErr='';
  if(casForm||/\/cas\/login|\/authserver\//.test(String(location.href||''))){
    ['showErrorTip','pwdErrorTip','nameErrorTip','captchaErrorTip'].forEach(function(id){
      var t=txt(id);
      if(t){ casErr += (casErr?' ':'')+t; }
    });
    var tips=document.querySelectorAll('.login-main .item-error-tip');
    for(var i=0;i<tips.length;i++){
      var t=String(tips[i].innerText||tips[i].textContent||'').replace(/\s+/g,' ').trim();
      if(t && casErr.indexOf(t)<0){ casErr += (casErr?' ':'')+t; }
    }
  }
  var person=!!el('person');
  var mainFrame=document.querySelector('#searchFrom')!=null||document.querySelector('[name=frame_main]')!=null;
  var title=String(document.title||'');
  var jwPath=/\/jsxsd\//.test(String(location.pathname||''));
  var loggedIn=!jwForm&&(person||mainFrame||(jwPath&&/教务/.test(title)&&!/登录/.test(title)));
  return {
    jwReady:jwReady,
    jwErr:jwErr,
    casReady:casReady,
    casErr:casErr,
    loggedIn:loggedIn,
    url:String(location.href||''),
    title:String(document.title||''),
    ready:document.readyState==='complete'
  };
})()
""".trimIndent()

    fun parseProbe(raw: String?): LoginPageState? {
        if (raw.isNullOrBlank() || raw == "null") return null
        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        return LoginPageState(
            jwxtFormReady = obj.optBoolean("jwReady"),
            portalFormReady = obj.optBoolean("casReady"),
            portalError = obj.optString("casErr"),
            jwxtError = obj.optString("jwErr"),
            loggedIn = obj.optBoolean("loggedIn"),
            url = obj.optString("url"),
            title = obj.optString("title"),
            pageReady = obj.optBoolean("ready")
        )
    }

    /** 复用页面 encryptPassword 生成密文写入 #saltPassword 并提交 #pwdFromId。 */
    fun buildPortalSubmitJs(username: String, password: String): String {
        val u = JSONObject.quote(username)
        val p = JSONObject.quote(password)
        return """
(function(u,p){
  var form=document.getElementById('pwdFromId');
  if(!form) return {ok:false,msg:'未找到统一身份认证表单'};
  var acc=form.querySelector('#username')||form.querySelector('input[name=username]');
  var pwd=form.querySelector('#password')||form.querySelector('input[name=passwordText]');
  var salt=form.querySelector('#pwdEncryptSalt');
  var hidden=form.querySelector('#saltPassword');
  if(!salt){ salt=document.getElementById('pwdEncryptSalt'); }
  if(!hidden){ hidden=document.getElementById('saltPassword'); }
  if(!acc||!pwd) return {ok:false,msg:'身份认证页尚未准备好'};
  function setVal(el,v){
    try{ el.removeAttribute('readonly'); }catch(e){}
    el.value=v;
    try{
      el.dispatchEvent(new Event('input',{bubbles:true}));
      el.dispatchEvent(new Event('change',{bubbles:true}));
    }catch(e){}
  }
  setVal(acc,u);
  setVal(pwd,p);
  if(typeof needCaptcha!=='undefined' && needCaptcha){
    return {ok:false,msg:'统一身份认证需要验证码，无法自动登录'};
  }
  var capDiv=form.querySelector('#captchaDiv');
  if(capDiv && !/(^|\s)hide(\s|$)/.test(String(capDiv.className||''))){
    return {ok:false,msg:'统一身份认证需要验证码，无法自动登录'};
  }
  try{
    var action=String(form.getAttribute('action')||form.action||'');
    if(action.indexOf('service=')<0){
      var m=/[?&]service=([^&#]+)/.exec(String(location.search||''));
      if(m){ form.setAttribute('action', action.split('?')[0]+'?service='+m[1]); }
    }
  }catch(e){}
  function firstTip(){
    var ids=['showErrorTip','pwdErrorTip','nameErrorTip','captchaErrorTip'];
    for(var i=0;i<ids.length;i++){
      var e=document.getElementById(ids[i]);
      var t=e?String(e.innerText||e.textContent||'').replace(/\s+/g,' ').trim():'';
      if(t) return t;
    }
    return '';
  }
  try{
    if(typeof window.encryptPassword==='function' && salt && hidden){
      hidden.value=window.encryptPassword(p,String(salt.value||''));
      try{ pwd.disabled=true; }catch(e){}
    }else if(typeof window.checkForm==='function'){
      var pass=window.checkForm();
      if(pass===false){ return {ok:false,msg:firstTip()||'统一身份认证信息校验未通过'}; }
    }else{
      return {ok:false,msg:'身份认证页脚本未就绪'};
    }
  }catch(e){
    return {ok:false,msg:'统一身份认证加密失败'};
  }
  try{
    form.submit();
  }catch(e){
    return {ok:false,msg:'统一身份认证提交失败'};
  }
  return {ok:true};
})($u,$p)
""".trimIndent()
    }

    /** 填入教务登录表单并调用 submitForm1() 或点击 #dl。 */
    fun buildJwxtSubmitJs(username: String, password: String): String {
        val u = JSONObject.quote(username)
        val p = JSONObject.quote(password)
        return """
(function(u,p){
  var acc=document.getElementById('userAccount');
  var pwd=document.getElementById('userPassword');
  if(!acc||!pwd) return {ok:false,msg:'登录页尚未准备好'};
  function setVal(el,v){
    el.value=v;
    try{
      el.dispatchEvent(new Event('input',{bubbles:true}));
      el.dispatchEvent(new Event('change',{bubbles:true}));
    }catch(e){}
  }
  setVal(acc,u);
  setVal(pwd,p);
  if(typeof window.submitForm1==='function'){ window.submitForm1(); return {ok:true}; }
  var dl=document.getElementById('dl');
  if(dl){ dl.click(); return {ok:true}; }
  return {ok:false,msg:'未找到登录入口'};
})($u,$p)
""".trimIndent()
    }
}
