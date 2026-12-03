package com.checkin.hub;

import org.json.JSONObject;

final class CheckinScripts {
    private CheckinScripts() {}

    /**
     * 公共判定逻辑：控件枚举 + 文案归一化 + 签到/已签判定。
     * 各站前端文案差异很大（New-API Vue 版是 "签到领 300"，英文站是 "Check in for 300"），
     * 所以这里用包含式匹配，并排除"删除/记录/规则"这类干扰项。
     */
    private static final String PREDICATES =
        "function norm(t){return (t||'').replace(/\\s+/g,'').toLowerCase();}" +
        "function controls(){return Array.from(document.querySelectorAll('button,a,[role=button]')).filter(function(e){return e.offsetParent!==null;});}" +
        "function signedText(t){t=norm(t);return /已签到|已完成签到|claimedtoday|alreadysigned|alreadyclaimed|alreadychecked|checkedintoday|已领取|今日已领取/.test(t);}" +
        "function signText(t){t=norm(t);" +
        "if(!t||signedText(t))return false;" +
        "if(/删除|取消|记录|历史|规则|说明|详情|帮助|delete|cancel|history|rule|detail|help/.test(t))return false;" +
        "return /签到|checkin|check-in/.test(t);}" +
        "function signed(){return controls().some(function(e){return signedText((e.innerText||e.value||'').trim());});}" +
        "function findSign(){var els=controls();for(var i=0;i<els.length;i++){" +
        "var e=els[i];if(signText((e.innerText||e.value||'').trim()))return e;}return null;}";

    /**
     * 网络录制钩子：劫持 fetch 与 XMLHttpRequest，把页面自己发出的请求
     * （method / url / headers / body / status / response）记进 window.__sqNet。
     *
     * 这是"学习模式"的基础——用户手动点一次签到，我们就能看到站点真实调用的
     * 接口和它携带的鉴权头，不必再去猜文案、猜 localStorage 键名。
     *
     * 全部使用单引号，避免 Java 字面量转义；不含换行，避免 ASI 问题。
     */
    static final String NET_HOOK =
        "(function(){" +
        "if(window.__sqHook)return;window.__sqHook=1;window.__sqNet=[];" +
        "function push(o){try{if(window.__sqNet.length<150)window.__sqNet.push(o);}catch(e){}}" +
        "function abs(u){try{return new URL(String(u),location.href).href;}catch(e){return String(u||'');}}" +
        "function hs(h){var out={};try{if(!h)return out;" +
        "if(typeof h.forEach==='function'&&typeof h.append==='function'){h.forEach(function(v,k){out[String(k)]=String(v);});}" +
        "else if(Array.isArray(h)){for(var i=0;i<h.length;i++){var p=h[i];if(p&&p.length===2)out[String(p[0])]=String(p[1]);}}" +
        "else if(typeof h==='object'){var ks=Object.keys(h);for(var j=0;j<ks.length;j++){out[ks[j]]=String(h[ks[j]]);}}" +
        "}catch(e){}return out;}" +
        "function clip(s,n){if(s===undefined||s===null)return '';s=String(s);return s.length>n?s.slice(0,n):s;}" +
        "var of=window.fetch;" +
        "if(of){window.fetch=function(input,init){" +
        "var url=abs(typeof input==='string'?input:((input&&input.url)||''));" +
        "var method=String((init&&init.method)||(input&&input.method)||'GET').toUpperCase();" +
        "var h=hs(init&&init.headers);var body=clip(init&&init.body,600);var t0=Date.now();" +
        "var p=of.apply(this,arguments);" +
        "try{p.then(function(r){" +
        "var e={k:'fetch',m:method,u:url,h:h,b:body,s:r.status,d:Date.now()-t0};push(e);" +
        "try{r.clone().text().then(function(t){e.r=clip(t,900);}).catch(function(){});}catch(x){}" +
        "}).catch(function(err){push({k:'fetch',m:method,u:url,h:h,b:body,err:String(err)});});}catch(x){}" +
        "return p;};}" +
        "var XP=XMLHttpRequest.prototype,xo=XP.open,xs=XP.send,xh=XP.setRequestHeader;" +
        "XP.open=function(m,u){try{this.__sq={k:'xhr',m:String(m||'GET').toUpperCase(),u:abs(u),h:{}};}catch(e){}return xo.apply(this,arguments);};" +
        "XP.setRequestHeader=function(k,v){try{if(this.__sq)this.__sq.h[String(k)]=String(v);}catch(e){}return xh.apply(this,arguments);};" +
        "XP.send=function(b){var x=this,rec=x.__sq;if(rec){rec.b=clip(b,600);" +
        "try{x.addEventListener('loadend',function(){rec.s=x.status;" +
        "try{rec.r=clip(x.responseText,900);}catch(e){}push(rec);});}catch(e){}}" +
        "return xs.apply(this,arguments);};" +
        "})()";

    /** 注入录制钩子（幂等，重复注入不会重复包装） */
    static String netHook(String resultVariable) {
        return NET_HOOK;
    }

    /** 导出录制到的请求列表（JSON 数组字符串） */
    static String netDump(String resultVariable) {
        String output = "window." + resultVariable;
        return "(function(){" + output + "=JSON.stringify(window.__sqNet||[]);})()";
    }

    /** 已录制的请求条数，用于界面上显示"钩子还活着" */
    static String netCount(String resultVariable) {
        String output = "window." + resultVariable;
        return "(function(){" + output + "=String((window.__sqNet||[]).length);})()";
    }

    /** 清空录制缓冲 */
    static String netClear(String resultVariable) {
        String output = "window." + resultVariable;
        return "(function(){window.__sqNet=[];" + output + "='1';})()";
    }

    /**
     * 从录制结果里挑出签到接口与余额接口，并还原鉴权头。
     * 打分依据：方法、路径关键词、状态码、响应体特征。
     * 鉴权头的值不硬编码，而是反查它来自哪个 localStorage 键，这样 token 轮换后仍可用。
     */
    static String learnSpec(String resultVariable) {
        String output = "window." + resultVariable;
        return "(function(){" +
            "function done(o){" + output + "=JSON.stringify(o);}" +
            "var list=window.__sqNet||[];" +
            "function host(u){try{return new URL(u).host;}catch(e){return '';}}" +
            // 路径与查询串分开：签到接口常带 ?timezone=... 这类附加参数，
            // 拆开后回放时能决定要不要带上。
            "function pathOf(u){try{var x=new URL(u);return x.pathname;}catch(e){return String(u||'').split('?')[0];}}" +
            "function queryOf(u){try{var x=new URL(u);return (x.search||'').replace(/^\\?/,'');}catch(e){return '';}}" +
            "function low(s){return String(s==null?'':s).toLowerCase();}" +
            "var me=location.host;" +
            "function sameHost(u){return host(u)===me;}" +
            "var CK=/(checkin|check-in|check_in|signin|sign-in|sign_in|clock|attendance|daily|claim|reward|签到|打卡)/;" +
            "var CBAD=/(login|logout|refresh|token|captcha|verify|sms|upload|password|register|history|record|list|notice|announce|stat)/;" +
            "var BAL=/(user\\/self|user\\/profile|\\/profile|\\/me\\b|balance|quota|credit|usage|account|wallet|subscription)/;" +
            "var BBAD=/(login|logout|refresh|token|captcha|verify|sms|upload|password|register|pay|order|topup|recharge|checkout|invoice|notice)/;" +
            "function scoreCheckin(e){" +
            "if(!sameHost(e.u))return -99;" +
            "var lp=low(pathOf(e.u)),s=0;" +
            // 写操作（POST/PUT）才是"执行签到"；GET 通常只是"查签到状态"。
            // 两者路径往往相同，所以写操作必须压过读操作。
            "if(e.m==='POST'||e.m==='PUT')s+=12;else if(e.m==='GET')s+=1;" +
            "if(CK.test(lp))s+=8;" +
            "if(CBAD.test(lp))s-=12;" +
            "if(e.s>=200&&e.s<300)s+=3;else if(e.s===401||e.s===403)s-=2;else if(e.s>=400)s-=3;" +
            "var r=low(e.r);" +
            "if(r){if(/今日已签到|已经签到|already\\s*(claimed|checked)/.test(r))s+=5;" +
            "if(/签到|checkin|check-in|claim/.test(r))s+=2;" +
            "if(/\"(success|code)\"\\s*:\\s*(true|0|\"0\")/.test(r))s+=2;}" +
            "return s;}" +
            "function scoreBalance(e){" +
            "if(!sameHost(e.u))return -99;" +
            "var lp=low(pathOf(e.u)),s=0;" +
            "if(e.m==='GET')s+=3;" +
            "if(BAL.test(lp))s+=6;" +
            "if(BBAD.test(lp))s-=12;" +
            "if(e.s>=200&&e.s<300)s+=3;" +
            "var r=low(e.r);" +
            "if(/\"?(quota|balance|credits?|remaining|remain_quota)\"?\\s*:/.test(r))s+=6;" +
            "return s;}" +
            "function best(fn,min){var b=null,bs=min;" +
            "for(var i=0;i<list.length;i++){var s=fn(list[i]);if(s>bs){bs=s;b=list[i];}}" +
            "return b?{e:b,s:bs}:null;}" +
            "function findKey(val){" +
            "try{var ks=['auth_token','access_token','token','authToken','jwt','id_token','api_key','key','user','userInfo','currentUser'];" +
            "for(var i=0;i<ks.length;i++){var v=localStorage.getItem(ks[i]);if(v&&val&&String(v).indexOf(val)>=0)return ks[i];}" +
            "for(var j=0;j<localStorage.length;j++){var k=localStorage.key(j),vv=localStorage.getItem(k);" +
            "if(vv&&val&&String(vv).indexOf(val)>=0)return k;}}catch(e){}return '';}" +
            "function hdrSpec(e){" +
            "var out=[],h=e.h||{},keys=Object.keys(h);" +
            "var skip={'content-length':1,'host':1,'origin':1,'referer':1,'user-agent':1,'accept':1,'accept-language':1,'content-type':1,'connection':1,'accept-encoding':1,'sec-fetch-mode':1,'sec-fetch-site':1,'sec-fetch-dest':1,'cookie':1};" +
            "for(var i=0;i<keys.length;i++){" +
            "var n=keys[i],v=String(h[n]),ln=n.toLowerCase();" +
            "if(skip[ln])continue;" +
            "if(ln==='authorization'){" +
            "var m=v.match(/^Bearer\\s+(.+)$/i);" +
            "if(m){out.push({n:'Authorization',k:'bearer',s:findKey(m[1].trim())});}" +
            "else{out.push({n:n,k:'literal',v:v});}continue;}" +
            "if(ln==='new-api-user'||ln==='x-user-id'){out.push({n:n,k:'uid'});continue;}" +
            "var src=findKey(v);" +
            "if(src)out.push({n:n,k:'store',s:src});else out.push({n:n,k:'literal',v:v});}" +
            "return out;}" +
            "var ci=best(scoreCheckin,7),ba=best(scoreBalance,9);" +
            "var out={ok:!!(ci||ba),n:list.length,checkin:null,balance:null};" +
            "if(ci)out.checkin={m:ci.e.m,p:pathOf(ci.e.u),q:queryOf(ci.e.u),hdr:hdrSpec(ci.e),score:ci.s};" +
            "if(ba)out.balance={m:ba.e.m,p:pathOf(ba.e.u),q:queryOf(ba.e.u),hdr:hdrSpec(ba.e),score:ba.s};" +
            "done(out);" +
            "})()";
    }

    /**
     * 按"学习"到的接口定义发起签到请求。
     * spec 形如 {"m":"POST","p":"/api/v1/user/checkin","hdr":[{"n":"Authorization","k":"bearer","s":"auth_token"}]}
     * 鉴权头优先按 spec 解析；spec 没给全时退回旧的自动探测（uid + token 键名链），
     * 保证老配置（只有 checkinApi 路径）行为不变。
     */
    static String apiCallEx(String resultVariable, String specJson, String expectedUrl) {
        String output = "window." + resultVariable;
        return "(function(){" + output + "=undefined;" +
            "function done(v){" + output + "=JSON.stringify({res:v});}" +
            "var spec={};try{spec=JSON.parse(" + JSONObject.quote(specJson) + ")||{};}catch(e){}" +
            "var path=spec.p||'';if(!path){done('失败：未配置接口');return;}" +
            // 学习到的查询串（如 ?timezone=Asia/Shanghai）回放时一并带上
            "if(spec.q&&String(spec.q).length>0&&path.indexOf('?')<0)path=path+'?'+spec.q;" +
            "if(location.origin!==new URL(" + JSONObject.quote(expectedUrl) + ").origin){done('失败：页面已跳转，请重新登录');return;}" +
            "function uid(){var ks=['user','userInfo','currentUser'];" +
            "for(var i=0;i<ks.length;i++){var r=localStorage.getItem(ks[i]);" +
            "if(r){try{var o=JSON.parse(r);if(o&&o.id>0)return o.id;}catch(e){}}}return null;}" +
            "function tok(){var ks=['auth_token','access_token','token','authToken','jwt','id_token'];" +
            "for(var i=0;i<ks.length;i++){var v=localStorage.getItem(ks[i]);" +
            "if(v){v=String(v).replace(/^Bearer\\s+/i,'').trim();if(v)return v;}}return null;}" +
            "function hdr(){" +
            "var h={},l=spec.hdr||[];" +
            "for(var i=0;i<l.length;i++){var it=l[i]||{},n=it.n;if(!n)continue;" +
            "var lk=String(n).toLowerCase();" +
            "if(lk==='cookie'||lk==='content-length'||lk==='host')continue;" +
            "if(it.k==='bearer'){var s=it.s?localStorage.getItem(it.s):null;if(!s)s=tok();" +
            "if(s)h[n]='Bearer '+String(s).replace(/^Bearer\\s+/i,'').trim();}" +
            "else if(it.k==='uid'){var u=uid();if(u)h[n]=String(u);}" +
            "else if(it.k==='store'){var sv=it.s?localStorage.getItem(it.s):null;if(sv)h[n]=String(sv);}" +
            "else if(it.k==='literal'){h[n]=String(it.v==null?'':it.v);}}" +
            "if(!h['Authorization']){var t=tok();if(t)h['Authorization']='Bearer '+t;}" +
            "if(!h['New-Api-User']){var u2=uid();if(u2)h['New-Api-User']=String(u2);}" +
            "return h;}" +
            "var headers=hdr();" +
            "var method=String(spec.m||'POST').toUpperCase();" +
            // 辅助函数声明放在最后的 return 之前：JS 有函数提升，放在这里调用同样有效，
            // 同时保持"方法体就是一条 return 拼接表达式"的形状（测试提取脚本依赖这点）。
            "function postCheckin(pth,hdrs,fin){" +
            "var ctl=new AbortController();var tm=setTimeout(function(){ctl.abort();},12000);" +
            "var opt={method:'POST',credentials:'include',redirect:'error',signal:ctl.signal,headers:hdrs};" +
            // 只有本来就是写方法录下来的 body 才复用；GET 状态的 body 不能带到 POST
            "if(spec.b&&spec.m&&String(spec.m).toUpperCase()!=='GET')opt.body=String(spec.b);" +
            "fetch(pth,opt)" +
            ".then(function(r){return r.text().then(function(t){" +
            "var d={};try{d=JSON.parse(t);}catch(e){}" +
            "var m=String(d.message||d.msg||(d.data&&d.data.message)||'');" +
            IS_ALREADY +
            "if(isAlready(r.status,m,t,d)){fin('已签到');return;}" +
            "if(!r.ok){fin('失败：HTTP '+r.status+(m?' '+m:''));return;}" +
            "if(d.success===false||(d.code!=null&&d.code!==0&&d.code!=='0')){fin('失败：'+(m||'接口返回失败'));return;}" +
            "var ok=d.success===true||d.code===0||d.code==='0'||d.status==='success';" +
            "if(ok){fin('API成功'+(m?': '+m:''));return;}" +
            "fin('API响应待确认'+(m?': '+m:''));" +
            "});}).catch(function(e){fin('失败：'+String(e));}).finally(function(){clearTimeout(tm);});" +
            "}" +
            // 学习到的签到接口可能是 GET（只查状态）——页面上「今日已签到」按钮已禁用时
            // 站点根本不会发 POST 请求。这种情况下先 GET 查状态：
            //   显示已签到 → 结束；显示未签到 → 改用 POST 同路径执行。
            "function getThenPost(){" +
            "fetch(path,{method:'GET',credentials:'include',redirect:'error',headers:headers})" +
            ".then(function(r){return r.text().then(function(t){" +
            "var d={};try{d=JSON.parse(t);}catch(e){}" +
            "var m=String(d.message||d.msg||(d.data&&d.data.message)||'');" +
            IS_ALREADY +
            "if(isAlready(r.status,m,t,d)){done('已签到');return;}" +
            // 状态里明确写了"未签到/可签到"→ 用 POST 去执行；
            // 状态不明时也试一次 POST，避免误判为已签到
            "postCheckin(path,headers,done);" +
            "});}).catch(function(e){postCheckin(path,headers,done);});" +
            "}" +
            "return (method==='GET'?getThenPost():postCheckin(path,headers,done));" +
            "})()";
    }

    /**
     * 探测当前页面是否已有签到入口（不点击）。
     * 返回 {probe:"signed"|"ready"|"none"}，供 Java 侧轮询等待 SPA 渲染完成。
     */
    static String domProbe(String resultVariable) {
        String output = "window." + resultVariable;
        return "(function(){" + output + "=undefined;" +
            "function done(v){" + output + "=JSON.stringify({probe:v});}" +
            PREDICATES +
            "if(signed()){done('signed');return;}" +
            "done(findSign()?'ready':'none');" +
            "})()";
    }

    /**
     * DOM 签到：点击签到入口，等 4 秒看站点是否把文案改成"已签到"。
     */
    static String domCheckin(String resultVariable) {
        String output = "window." + resultVariable;
        return "(function(){" + output + "=undefined;" +
            "function done(v){" + output + "=JSON.stringify({res:v});}" +
            PREDICATES +
            "if(signed()){done('已签到');return;}" +
            "var e=findSign();" +
            "if(!e){done('未找到签到功能');return;}" +
            "if(e.disabled||e.getAttribute('aria-disabled')==='true'){done('按钮不可用，待确认');return;}" +
            "e.click();setTimeout(function(){done(signed()?'已签到':'已点击');},4000);" +
            "})()";
    }

    /**
     * "今天已经签过" 的统一判定。
     * 各家返回的说法不统一，实测见过：
     *   星驰      HTTP 409  {"message":"already checked in today"}
     *   New-API   {"message":"今日已签到"}
     *   英文站     {"message":"Already claimed"} / "already signed"
     * 早期版本只匹配 "already claimed"，把星驰的 409 当成了失败，卡片显示红色"失败"。
     *
     * 注意：这段正则会被拼进 JS 的单引号字符串字面量，\s 会被 JS 吞掉变成普通 s，
     * 所以空白一律用 [ ]* 表达，不用 \s。
     */
    private static final String ALREADY_RE =
        "今日已签到|已经签到|已签到|已领取|重复签到|" +
        "already[ ]*(claimed|checked|signed|sign|done)|" +
        "check(ed)?[ ]*in[ ]*today|today[ ]*(already[ ]*)?(claimed|checked)|" +
        "今日已领取|今天已领取";

    /** 从状态码 + 响应体判断是不是"今天已经签过" */
    private static final String IS_ALREADY =
        "function isAlready(status,msg,body,d){" +
        "var t=String(msg||'')+' '+String(body||'');" +
        "if(/" + ALREADY_RE + "/i.test(t))return true;" +
        // 409 在签到语义下就是"重复签到"；但若响应里带了明确的业务错误码，
        // 说明是别的原因（比如参数冲突），不能当成已签到。
        "if(status===409){" +
        "var code=d&&(d.code!=null?d.code:(d.data&&d.data.code));" +
        "if(code==null||code===0||code==='0'||code==='ALREADY_CHECKED'||code==='REPEAT_CHECKIN')return true;" +
        "}" +
        "return false;}";

    /**
     * API 签到（老路径：只给一个路径，鉴权全靠自动探测）。
     * 除 Cookie 外，若站点把令牌放在 localStorage（新版 New-API / sub2api 前端使用
     * auth_token + Authorization: Bearer），一并带上；否则接口返回
     * 401 {"code":"UNAUTHORIZED","message":"Authorization header is required"}。
     * 返回 "失败：HTTP 401 ..." 时，调用方会回退到 DOM 签到。
     */
    static String apiPost(String resultVariable, String path, String expectedUrl) {        String output = "window." + resultVariable;
        return "(function(){" + output + "=undefined;" +
            "function done(v){" + output + "=JSON.stringify({res:v});}" +
            "if(location.origin!==new URL(" + JSONObject.quote(expectedUrl) + ").origin){done('失败：页面已跳转，请重新登录');return;}" +
            "function uid(){var ks=['user','userInfo','currentUser'];" +
            "for(var i=0;i<ks.length;i++){var r=localStorage.getItem(ks[i]);" +
            "if(r){try{var o=JSON.parse(r);if(o&&o.id>0)return o.id;}catch(e){}}}return null;}" +
            "function tok(){var ks=['auth_token','access_token','token','authToken','jwt','id_token'];" +
            "for(var i=0;i<ks.length;i++){var v=localStorage.getItem(ks[i]);" +
            "if(v){v=String(v).replace(/^Bearer\\s+/i,'').trim();if(v)return v;}}return null;}" +
            "var id=uid(),headers={};if(id)headers['New-Api-User']=String(id);" +
            "var tk=tok();if(tk)headers['Authorization']='Bearer '+tk;" +
            "var controller=new AbortController();var timer=setTimeout(function(){controller.abort();},10000);" +
            "fetch(" + JSONObject.quote(path) + ",{method:'POST',credentials:'include',redirect:'error',signal:controller.signal,headers:headers})" +
            ".then(function(r){return r.text().then(function(t){" +
            "var d={};try{d=JSON.parse(t);}catch(e){}" +
            "var m=String(d.message||d.msg||(d.data&&d.data.message)||'');" +
            IS_ALREADY +
            "if(isAlready(r.status,m,t,d)){done('已签到');return;}" +
            "if(!r.ok){done('失败：HTTP '+r.status+(m?' '+m:''));return;}" +
            "if(d.success===false||(d.code!=null&&d.code!==0&&d.code!=='0')){done('失败：'+(m||'接口返回失败'));return;}" +
            "var ok=d.success===true||d.code===0||d.code==='0'||d.status==='success';" +
            "if(ok){done('API成功'+(m?': '+m:''));return;}" +
            "done('API响应待确认'+(m?': '+m:''));" +
            "});}).catch(function(e){done('失败：'+String(e));}).finally(function(){clearTimeout(timer);});" +
            "})()";
    }

    /**
     * 读余额。
     * learnedPath 是"学习模式"录到的真实余额接口，会排在探测链最前面；
     * 为空时退回三条通用猜测（经典 one-api / sub2api / 通用 REST）。
     */
    static String readBalance(String resultVariable, String learnedPath) {
        return readBalance(resultVariable, learnedPath, "");
    }

    /**
     * 读余额。
     * learnedPath 是"学习模式"录到的真实余额接口，会排在探测链最前面；
     * learnedQuery 是它附带的查询串（如 ?timezone=Asia/Shanghai），回放时一并带上。
     * 为空时退回三条通用猜测（经典 one-api / sub2api / 通用 REST）。
     */
    static String readBalance(String resultVariable, String learnedPath, String learnedQuery) {
        String output = "window." + resultVariable;
        return "(function(){" + output + "=undefined;" +
            "function done(b,src){" + output + "=JSON.stringify({bal:b==null?null:String(b),src:src});}" +
            "function num(v){if(v==null||v==='')return null;if(typeof v==='string'){v=v.replace(/,/g,'').trim();var m=v.match(/-?\\d+(?:\\.\\d+)?/);if(!m)return null;v=m[0];}var n=Number(v);return isFinite(n)?n:null;}" +
            "function money(n){" +
            "if(n==null)return null;if(Math.abs(n)<0.01&&n!==0)return n.toFixed(4);" +
            "if(Math.abs(n)<1000)return n.toFixed(2);return n.toFixed(2);}" +
            "function fromObject(d){" +
            "if(!d||typeof d!=='object')return null;var data=d.data&&typeof d.data==='object'?d.data:d;" +
            "var keys=['quota','balance','remaining','remaining_balance','available_balance','available','credit','credits','amount','total_available'];var scales={'quota':500000};" +
            "for(var i=0;i<keys.length;i++){var k=keys[i],n=num(data[k]);if(n!=null)return {n:n,key:k,scale:scales[k]||1};}" +
            "var nested=['billing','subscription','account','user','wallet'];for(var j=0;j<nested.length;j++){var r=fromObject(data[nested[j]]);if(r)return r;}" +
            "return null;" +
            "}" +
            "function parseText(){" +
            "var t=(document.body&&document.body.innerText)||'';" +
            "var compact=t.replace(/\\s+/g,' ').trim();" +
            "var card=compact.match(/(?:账户余额|账户额度|当前余额|可用余额|余额|额度)\\s*[:：]?\\s*([-+]?[\\$\\u00a5\\uffe5]?\\s*-?\\d[\\d,]*(?:\\.\\d+)?)/i);" +
            "if(!card){var groups=Array.from(document.querySelectorAll('body *')).filter(function(e){var s=getComputedStyle(e);return s&&s.display!=='contents'&&!e.children.length&&e.offsetParent!==null;});for(var g=0;g<groups.length;g++){var e=groups[g],tx=(e.innerText||e.textContent||'').trim(),p=e.parentElement;if(!/^(余额|额度|balance|remaining)$/i.test(tx)||!p)continue;var pt=(p.innerText||p.textContent||'').replace(/\\s+/g,' ').trim();var gm=pt.match(/([-+]?[\\$\\u00a5\\uffe5]?\\s*-?\\d[\\d,]*(?:\\.\\d+)?)/);if(gm){card=gm;break;}}}" +
            "if(card){var cr=card[1].replace(/\\s/g,''),cc=cr.charAt(0);if(cc!=='$'&&cc!=='\\u00a5'&&cc!=='\\uffe5')cc='';var cn=num(cr);if(cn!=null)return cc+cn.toFixed(2);}" +
            "var lines=t.split(/\\n+/).map(function(x){return x.trim();}).filter(Boolean);var cand=[];" +
            "for(var i=0;i<lines.length;i++){var line=lines[i];if(!/余额|额度|balance|remaining/i.test(line))continue;" +
            "var m=line.match(/(-?[\\$\\u00a5\\uffe5]?\\s*-?\\d[\\d,]*(?:\\.\\d+)?)/);if(m)cand.push({raw:m[1].replace(/\\s/g,''),line:line});}" +
            "if(!cand.length){var m=t.match(/(?:余额|额度|balance|remaining)[^\\d\\-\\$\\u00a5\\uffe5]{0,24}(-?[\\$\\u00a5\\uffe5]?\\s*-?\\d[\\d,]*(?:\\.\\d+)?)/i);if(m)cand.push({raw:m[1].replace(/\\s/g,''),line:''});}" +
            "if(!cand.length)return null;cand.sort(function(a,b){var sa=(/[\\$\\u00a5\\uffe5]/.test(a.raw)?4:0)+(/\\./.test(a.raw)?2:0);var sb=(/[\\$\\u00a5\\uffe5]/.test(b.raw)?4:0)+(/\\./.test(b.raw)?2:0);return sb-sa;});" +
            "var raw=cand[0].raw,currency=raw.charAt(0);if(currency!=='$'&&currency!=='\\u00a5'&&currency!=='\\uffe5')currency='';" +
            "var n=num(raw);return n==null?null:(currency+n.toFixed(2));" +
            "}" +
            "function uid(){var ks=['user','userInfo','currentUser'];for(var i=0;i<ks.length;i++){var r=localStorage.getItem(ks[i]);if(r){try{var o=JSON.parse(r);if(o&&o.id>0)return o.id;}catch(e){}}}return null;}" +
            "function tok(){var ks=['auth_token','access_token','token','authToken','jwt','id_token'];" +
            "for(var i=0;i<ks.length;i++){var v=localStorage.getItem(ks[i]);" +
            "if(v){v=String(v).replace(/^Bearer\\s+/i,'').trim();if(v)return v;}}return null;}" +
            "var id=uid(),headers={};if(id)headers['New-Api-User']=String(id);" +
            "var tk=tok();if(tk)headers['Authorization']='Bearer '+tk;" +
            "var lp=" + JSONObject.quote(learnedPath) + ";" +
            "var lq=" + JSONObject.quote(learnedQuery) + ";" +
            "if(lp&&lq&&lp.indexOf('?')<0)lp=lp+'?'+lq;" +
            "var eps=[lp,'/api/user/self','/api/v1/user/profile','/api/v1/auth/me'];" +
            "var seen={};eps=eps.filter(function(x){if(!x||seen[x])return false;seen[x]=1;return true;});" +
            "function tryEp(i){" +
            "if(i>=eps.length){done(parseText(),'text');return;}" +
            "fetch(eps[i],{credentials:'include',headers:headers})" +
            ".then(function(r){return r.ok?r.json():null;})" +
            ".then(function(d){var x=d?fromObject(d):null;" +
            "if(x){var n=x.n/x.scale;var text=x.key==='quota'?'$'+money(n):(x.key==='credit'||x.key==='credits'?String(n):money(n));done(text,'api');}" +
            "else{tryEp(i+1);}})" +
            ".catch(function(){tryEp(i+1);});" +
            "}" +
            "tryEp(0);" +
            "})()";
    }
}
