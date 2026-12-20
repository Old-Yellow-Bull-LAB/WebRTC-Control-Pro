package oybl.webrtccontrol;

import android.graphics.Bitmap;
import android.net.Uri;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class WebViewWebRtcHook{
    private static final String TAG = "WebrtcControl[WV]: ";
    private static final Set<String> HOOKED_CLIENT_CLASSES =
        Collections.synchronizedSet(new HashSet<String>());
    private static final Set<String> HOOKED_CHROME_CLASSES =
        Collections.synchronizedSet(new HashSet<String>());

    private WebViewWebRtcHook(){ }

    static void install(final LoadPackageParam lpparam,
                        final boolean filterLocalIp,
                        final boolean blockStun,
                        final boolean maskMediaDevices,
                        final boolean blockEgressProbes,
                        final boolean blockDnsProbes,
                        final boolean blockProxyDetect){
        if (!filterLocalIp && !blockStun && !maskMediaDevices
                && !blockEgressProbes && !blockDnsProbes && !blockProxyDetect) return;

        final String jsPayload = buildInjectionScript(
            filterLocalIp, blockStun, maskMediaDevices,
            blockEgressProbes, blockDnsProbes, blockProxyDetect
        );

        try{
            XposedBridge.hookAllConstructors(WebView.class, new XC_MethodHook(){
                @Override
                protected void afterHookedMethod(MethodHookParam param){
                    XposedBridge.log(TAG + "WebView created in " + lpparam.packageName
                        + " (" + (param.thisObject == null ? "null" : param.thisObject.getClass().getName()) + ")");
                }
            });
        }catch (Throwable t){
            XposedBridge.log(TAG + "WebView ctor hook failed: " + t.getMessage());
        }

        hookWebViewClientClass(WebViewClient.class, jsPayload, blockEgressProbes, blockDnsProbes, blockProxyDetect);
        hookWebChromeClientClass(WebChromeClient.class, jsPayload);

        try{
            XposedHelpers.findAndHookMethod(
                WebView.class,
                "setWebViewClient",
                WebViewClient.class,
                new XC_MethodHook(){
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param){
                        Object client = param.args[0];
                        if (client != null){
                            hookWebViewClientClass(
                                client.getClass(), jsPayload,
                                blockEgressProbes, blockDnsProbes, blockProxyDetect
                            );
                        }
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "setWebViewClient hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                WebView.class,
                "setWebChromeClient",
                WebChromeClient.class,
                new XC_MethodHook(){
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param){
                        Object client = param.args[0];
                        if (client != null){
                            hookWebChromeClientClass(client.getClass(), jsPayload);
                        }
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "setWebChromeClient hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                WebView.class,
                "loadUrl",
                String.class,
                new XC_MethodHook(){
                    @Override
                    protected void afterHookedMethod(MethodHookParam param){
                        Object urlObj = param.args[0];
                        if (urlObj instanceof String && !((String) urlObj).startsWith("javascript:")){
                            injectImmediate(param.thisObject, jsPayload, "loadUrl:" + urlObj);
                        }
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "loadUrl(String) hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                WebView.class,
                "loadUrl",
                String.class,
                Map.class,
                new XC_MethodHook(){
                    @Override
                    protected void afterHookedMethod(MethodHookParam param){
                        Object urlObj = param.args[0];
                        if (urlObj instanceof String && !((String) urlObj).startsWith("javascript:")){
                            injectImmediate(param.thisObject, jsPayload, "loadUrlMap:" + urlObj);
                        }
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "loadUrl(String,Map) hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                WebView.class,
                "reload",
                new XC_MethodHook(){
                    @Override
                    protected void afterHookedMethod(MethodHookParam param){
                        injectImmediate(param.thisObject, jsPayload, "reload");
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "reload hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                WebView.class,
                "onAttachedToWindow",
                new XC_MethodHook(){
                    @Override
                    protected void afterHookedMethod(MethodHookParam param){
                        injectImmediate(param.thisObject, jsPayload, "onAttachedToWindow");
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "onAttachedToWindow hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                WebView.class,
                "loadDataWithBaseURL",
                String.class,
                String.class,
                String.class,
                String.class,
                String.class,
                new XC_MethodHook(){
                    @Override
                    protected void afterHookedMethod(MethodHookParam param){
                        injectImmediate(param.thisObject, jsPayload, "loadDataWithBaseURL");
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "loadDataWithBaseURL hook failed: " + t.getMessage());
        }
    }

    private static boolean isDnsProbeUrl(String url){
        return url.contains("browserleaks.net")
            || url.contains("surfsharkdns.com")
            || url.contains("fastly.net")
            || url.contains("fastlylb.net")
            || url.contains("dns.ai110.cc")
            || url.contains("/api/dnsleak")
            || url.contains("dns.mobileproxy.space")
            || url.contains("dns_result")
            || url.contains("dnsleaktest.com")
            || url.contains("ipleak.net")
            || url.contains("bash.ws")
            || url.contains(".dns4.")
            || url.contains(".dns6.")
            || url.contains("pixel.gif")
            || url.matches(".*https?://[0-9]+-[0-9a-f]{12,}\\..+");
    }

    private static boolean isEgressProbeUrl(String url){
        return url.contains("itdog.cn")
            || url.contains("necaptcha.nosdn.127.net")
            || url.contains("perfops.byte-test.com")
            || url.contains("/cdn-cgi/trace")
            || url.contains("edge.ai110.cc")
            || url.contains("api4.ipify.org")
            || url.contains("api6.ipify.org")
            || url.contains("api.ipify.org")
            || url.contains("api-ipv6.ip.sb")
            || url.contains("ipv6.icanhazip.com")
            || url.contains("v6.ident.me");
    }

    private static boolean isProxyDetectUrl(String url){
        return url.contains("api.ippure.com")
            || url.contains("ipinfo.io")
            || url.contains("myip.ipip.net")
            || url.contains("ipapi.co")
            || url.contains("ip-api.com")
            || url.contains("ipwho.is")
            || url.contains("whoer.net")
            || url.contains("/api/info/ip-basic")
            || url.contains("/api/info/ip-risk")
            || url.contains("/api/info/ipleak")
            || url.contains("/api/info/asn/botclass")
            || url.contains("/api/info/ip-batch-abstract")
            || url.contains("/api/gateway/bilibili")
            || url.contains("/api/beacon/")
            || url.contains("/api/risk")
            || url.contains("/api/geo")
            || url.contains("/api/info")
            || url.contains("/api/env/")
            || url.contains("/api/event");
    }

    private static WebResourceResponse blockedJsonResponse(){
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Access-Control-Allow-Origin", "*");
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse(
            "application/json",
            "UTF-8",
            200,
            "OK",
            headers,
            new ByteArrayInputStream("{}".getBytes(StandardCharsets.UTF_8))
        );
    }

    private static WebResourceResponse blockedEmptyResponse(){
        Map<String, String> headers = new HashMap<String, String>();
        headers.put("Access-Control-Allow-Origin", "*");
        headers.put("Cache-Control", "no-store");
        return new WebResourceResponse(
            "text/plain",
            "UTF-8",
            204,
            "No Content",
            headers,
            new ByteArrayInputStream(new byte[0])
        );
    }

    private static void hookWebViewClientClass(Class<?> cls,
                                               final String jsPayload,
                                               final boolean blockEgressProbes,
                                               final boolean blockDnsProbes,
                                               final boolean blockProxyDetect){
        if (cls == null) return;
        String name = cls.getName();
        if (!HOOKED_CLIENT_CLASSES.add(name)) return;

        if (blockDnsProbes || blockEgressProbes || blockProxyDetect){
            try{
                XposedHelpers.findAndHookMethod(
                    cls,
                    "shouldInterceptRequest",
                    WebView.class,
                    WebResourceRequest.class,
                    new XC_MethodHook(){
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param){
                            Object reqObj = param.args[1];
                            if (!(reqObj instanceof WebResourceRequest)) return;
                            WebResourceRequest req = (WebResourceRequest) reqObj;
                            if (req.isForMainFrame()) return;
                            Uri uri = req.getUrl();
                            if (uri == null) return;
                            String url = uri.toString().toLowerCase(Locale.ROOT);
                            if (blockDnsProbes && isDnsProbeUrl(url)){
                                XposedBridge.log(TAG + "blocked DNS probe: " + url);
                                param.setResult(blockedJsonResponse());
                                return;
                            }
                            if (blockEgressProbes && isEgressProbeUrl(url)){
                                XposedBridge.log(TAG + "blocked egress probe: " + url);
                                param.setResult(blockedEmptyResponse());
                                return;
                            }
                            if (blockProxyDetect && isProxyDetectUrl(url)){
                                XposedBridge.log(TAG + "blocked proxy detect: " + url);
                                param.setResult(blockedJsonResponse());
                            }
                        }
                    }
                );
                XposedBridge.log(TAG + "hooked shouldInterceptRequest on " + name);
            }catch (Throwable ignored){ }

            try{
                XposedHelpers.findAndHookMethod(
                    cls,
                    "shouldInterceptRequest",
                    WebView.class,
                    String.class,
                    new XC_MethodHook(){
                        @Override
                        protected void beforeHookedMethod(MethodHookParam param){
                            if (!(param.args[1] instanceof String)) return;
                            String url = ((String) param.args[1]).toLowerCase(Locale.ROOT);
                            if (blockDnsProbes && isDnsProbeUrl(url)){
                                XposedBridge.log(TAG + "blocked DNS probe(str): " + url);
                                param.setResult(blockedJsonResponse());
                                return;
                            }
                            if (blockEgressProbes && isEgressProbeUrl(url)){
                                XposedBridge.log(TAG + "blocked egress probe(str): " + url);
                                param.setResult(blockedEmptyResponse());
                                return;
                            }
                            if (blockProxyDetect && isProxyDetectUrl(url)){
                                XposedBridge.log(TAG + "blocked proxy detect(str): " + url);
                                param.setResult(blockedJsonResponse());
                            }
                        }
                    }
                );
            }catch (Throwable ignored){ }
        }

        try{
            XposedHelpers.findAndHookMethod(
                cls,
                "onPageStarted",
                WebView.class,
                String.class,
                Bitmap.class,
                new XC_MethodHook(){
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param){
                        injectImmediate(param.args[0], jsPayload, "onPageStarted:" + param.args[1]);
                    }
                }
            );
            XposedBridge.log(TAG + "hooked onPageStarted on " + name);
        }catch (Throwable ignored){ }

        try{
            XposedHelpers.findAndHookMethod(
                cls,
                "onPageFinished",
                WebView.class,
                String.class,
                new XC_MethodHook(){
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param){
                        injectImmediate(param.args[0], jsPayload, "onPageFinished:" + param.args[1]);
                    }
                }
            );
        }catch (Throwable ignored){ }
    }

    private static void hookWebChromeClientClass(Class<?> cls, final String jsPayload){
        if (cls == null) return;
        String name = cls.getName();
        if (!HOOKED_CHROME_CLASSES.add(name)) return;

        try{
            XposedHelpers.findAndHookMethod(
                cls,
                "onProgressChanged",
                WebView.class,
                int.class,
                new XC_MethodHook(){
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param){
                        int progress = ((Integer) param.args[1]).intValue();
                        if (progress >= 5 && progress <= 40){
                            injectImmediate(param.args[0], jsPayload, "onProgressChanged:" + progress);
                        }
                    }
                }
            );
            XposedBridge.log(TAG + "hooked onProgressChanged on " + name);
        }catch (Throwable ignored){ }
    }

    private static void injectImmediate(Object viewObj, final String js, final String source){
        if (!(viewObj instanceof WebView)) return;
        final WebView webView = (WebView) viewObj;
        final ValueCallback<String> cb = new ValueCallback<String>(){
            @Override
            public void onReceiveValue(String value){
                if (source != null && source.startsWith("onPageStarted")){
                    XposedBridge.log(TAG + "eval result (" + source + ") = " + value);
                }
            }
        };
        try{
            webView.evaluateJavascript(js, cb);
        }catch (Throwable ignored){
            webView.post(new Runnable(){
                @Override
                public void run(){
                    try{
                        webView.evaluateJavascript(js, cb);
                    }catch (Throwable t){
                        XposedBridge.log(TAG + "eval failed (" + source + "): " + t.getMessage());
                    }
                }
            });
        }
    }

    private static String buildInjectionScript(boolean filterLocalIp,
                                                 boolean blockStun,
                                                 boolean maskMediaDevices,
                                                 boolean blockEgressProbes,
                                                 boolean blockDnsProbes,
                                                 boolean blockProxyDetect){
        StringBuilder sb = new StringBuilder();
        sb.append("(function(){");
        sb.append("'use strict';");
        sb.append("if(window.__webrtcCtrlV4)return 'already';");
        sb.append("window.__webrtcCtrlV4=true;");

        sb.append("try{console.log('[WebrtcControl]已注入:'+location.href);}catch(e){}");
        sb.append("function showBadge(){try{");
        sb.append("if(!document.body||document.getElementById('__wrtc_badge'))return;");
        sb.append("var d=document.createElement('div');d.id='__wrtc_badge';");
        sb.append("d.textContent='WebRTC防护已注入';");
        sb.append("d.style.cssText='position:fixed;right:12px;bottom:18px;z-index:2147483647;");
        sb.append("padding:6px 12px;border-radius:999px;background:rgba(18,44,29,0.92);");
        sb.append("color:#34C759;font:600 12px sans-serif;pointer-events:none;");
        sb.append("border:1px solid rgba(52,199,89,0.45);transition:opacity 0.5s;';");
        sb.append("document.body.appendChild(d);");
        sb.append("setTimeout(function(){d.style.opacity='0';setTimeout(function(){if(d.parentNode)d.parentNode.removeChild(d);},600);},3000);");
        sb.append("}catch(e){}}");
        sb.append("if(document.body)showBadge();else document.addEventListener('DOMContentLoaded',showBadge);");

        sb.append("function isPrivIp(raw){");
        sb.append("if(!raw)return false;");
        sb.append("var s=String(raw).trim().toLowerCase();");
        sb.append("if(s.indexOf('.local')!==-1)return true;");
        sb.append("var m=s.match(/\\[([^\\]]+)\\]/);if(m)s=m[1];");
        sb.append("s=s.split('%')[0];");
        sb.append("if(/^(0\\.|10\\.|127\\.|169\\.254\\.|192\\.168\\.|192\\.0\\.0\\.|192\\.0\\.2\\.|192\\.31\\.196\\.|192\\.52\\.193\\.|192\\.88\\.99\\.|192\\.175\\.48\\.|198\\.51\\.100\\.|203\\.0\\.113\\.)/.test(s))return true;");
        sb.append("if(/^100\\.(6[4-9]|[7-9]\\d|1[01]\\d|12[0-7])\\./.test(s))return true;");
        sb.append("if(/^172\\.(1[6-9]|2\\d|3[01])\\./.test(s))return true;");
        sb.append("if(/^198\\.(18|19)\\./.test(s))return true;");
        sb.append("if(/^(22[4-9]|23\\d|24\\d|25[0-5])\\./.test(s))return true;");
        sb.append("if(/^(fc|fd|fe8|fe9|fea|feb|fec|fed|fee|fef|ff|::1$|::$)/.test(s))return true;");
        sb.append("return false;}");

        sb.append("function isPrivCand(c){");
        sb.append("if(!c)return false;");
        sb.append("if(c.address&&isPrivIp(c.address))return true;");
        sb.append("if(c.type==='host')return true;");
        sb.append("var line=c.candidate||'';");
        sb.append("if(line.indexOf('.local')!==-1||/\\btyp\\s+host\\b/i.test(line))return true;");
        sb.append("var ips=line.match(/(?:(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)/g)||[];");
        sb.append("for(var i=0;i<ips.length;i++){if(isPrivIp(ips[i]))return true;}");
        sb.append("var parts=line.split(/\\s+/);");
        sb.append("for(var j=0;j<parts.length;j++){if(parts[j].indexOf(':')!==-1&&parts[j].indexOf('a=')!==0&&isPrivIp(parts[j]))return true;}");
        sb.append("return false;}");

        sb.append("function cleanSdp(sdp){");
        sb.append("if(!sdp)return sdp;");
        sb.append("var lines=String(sdp).split(/\\r?\\n/);var out=[];");
        sb.append("for(var i=0;i<lines.length;i++){var ln=lines[i];");
        sb.append("if(ln.indexOf('a=candidate:')===0&&isPrivCand({candidate:ln}))continue;");
        sb.append("if(ln.indexOf('c=IN IP4 ')===0&&isPrivIp(ln.slice(9)))ln='c=IN IP4 0.0.0.0';");
        sb.append("else if(ln.indexOf('c=IN IP6 ')===0&&isPrivIp(ln.slice(9)))ln='c=IN IP6 ::';");
        sb.append("out.push(ln);}return out.join('\\r\\n');}");

        if (filterLocalIp || blockStun){
            sb.append("function patchProto(Orig){");
            sb.append("if(!Orig||!Orig.prototype||Orig.prototype.__webrtcPatched)return;");
            sb.append("Orig.prototype.__webrtcPatched=true;");
            if (filterLocalIp){
                sb.append("var p=Orig.prototype;");
                sb.append("var origAdd=p.addEventListener;");
                sb.append("if(origAdd){p.addEventListener=function(t,fn,o){");
                sb.append("if(t==='icecandidate'&&typeof fn==='function'){");
                sb.append("return origAdd.call(this,t,function(e){if(e&&e.candidate&&isPrivCand(e.candidate))return;return fn.call(this,e);},o);}");
                sb.append("return origAdd.call(this,t,fn,o);};}");
                sb.append("var iceDesc=Object.getOwnPropertyDescriptor(p,'onicecandidate');");
                sb.append("if(iceDesc&&iceDesc.set){Object.defineProperty(p,'onicecandidate',{configurable:true,");
                sb.append("get:function(){return this.__origOnIce||null;},");
                sb.append("set:function(fn){this.__origOnIce=fn;");
                sb.append("var w=typeof fn==='function'?function(e){if(e&&e.candidate&&isPrivCand(e.candidate))return;return fn.call(this,e);}:fn;");
                sb.append("iceDesc.set.call(this,w);}});}");
                sb.append("var ldDesc=Object.getOwnPropertyDescriptor(p,'localDescription');");
                sb.append("if(ldDesc&&ldDesc.get){Object.defineProperty(p,'localDescription',{configurable:true,");
                sb.append("get:function(){var d=ldDesc.get.call(this);if(!d||!d.sdp)return d;return {type:d.type,sdp:cleanSdp(d.sdp),toJSON:function(){return {type:d.type,sdp:cleanSdp(d.sdp)};}};}});}");
                sb.append("var origOffer=p.createOffer;if(origOffer){p.createOffer=function(){return origOffer.apply(this,arguments).then(function(o){if(o&&o.sdp)return {type:o.type,sdp:cleanSdp(o.sdp)};return o;});};}");
                sb.append("var origAnswer=p.createAnswer;if(origAnswer){p.createAnswer=function(){return origAnswer.apply(this,arguments).then(function(a){if(a&&a.sdp)return {type:a.type,sdp:cleanSdp(a.sdp)};return a;});};}");
            }
            sb.append("}");
            sb.append("function wrapCtor(name){var Orig=window[name];if(!Orig)return;patchProto(Orig);");
            if (blockStun){
                sb.append("var Wrapped=function(cfg,cons){cfg=cfg?Object.assign({},cfg):{};cfg.iceServers=[];return cons!==undefined?new Orig(cfg,cons):new Orig(cfg);};");
                sb.append("Wrapped.prototype=Orig.prototype;Object.setPrototypeOf(Wrapped,Orig);window[name]=Wrapped;");
            }
            sb.append("}wrapCtor('RTCPeerConnection');wrapCtor('webkitRTCPeerConnection');");
        }

        if (maskMediaDevices){
            sb.append("try{if(navigator.mediaDevices&&typeof navigator.mediaDevices.enumerateDevices==='function'){");
            sb.append("navigator.mediaDevices.enumerateDevices=function(){return Promise.resolve([]);};}}catch(e){}");
        }

        if (blockDnsProbes || blockEgressProbes || blockProxyDetect){
            StringBuilder reParts = new StringBuilder();
            if (blockDnsProbes){
                reParts.append("browserleaks\\.net|surfsharkdns\\.com|fastly\\.net|fastlylb\\.net|dns\\.ai110\\.cc|\\/api\\/dnsleak|dns\\.mobileproxy\\.space|dns_result|dnsleaktest\\.com|ipleak\\.net|bash\\.ws|\\.dns[46]\\.|pixel\\.gif|\\/\\/[0-9]+-[0-9a-f]{12,}\\.");
            }
            if (blockEgressProbes){
                if (reParts.length() > 0) reParts.append("|");
                reParts.append("itdog\\.cn|necaptcha\\.nosdn\\.127\\.net|perfops\\.byte-test\\.com|\\/cdn-cgi\\/trace|edge\\.ai110\\.cc|api[46]?\\.ipify\\.org|api-ipv6\\.ip\\.sb|ipv6\\.icanhazip\\.com|v6\\.ident\\.me");
            }
            if (blockProxyDetect){
                if (reParts.length() > 0) reParts.append("|");
                reParts.append("api\\.ippure\\.com|ipinfo\\.io|myip\\.ipip\\.net|ipapi\\.co|ip-api\\.com|ipwho\\.is|whoer\\.net|\\/api\\/info\\/ip-basic|\\/api\\/info\\/ip-risk|\\/api\\/info\\/ipleak|\\/api\\/info\\/asn\\/botclass|\\/api\\/info\\/ip-batch-abstract|\\/api\\/gateway\\/bilibili|\\/api\\/beacon\\/|\\/api\\/risk|\\/api\\/geo|\\/api\\/info|\\/api\\/env\\/|\\/api\\/event");
            }
            String pattern = reParts.toString();
            sb.append("try{var __wrtcRe=/").append(pattern).append("/i;");
            sb.append("var origFetch=window.fetch;if(typeof origFetch==='function'){");
            sb.append("window.fetch=function(input,init){var u=typeof input==='string'?input:(input&&input.url?input.url:'');");
            sb.append("if(__wrtcRe.test(String(u))){return Promise.resolve(new Response('{}',{status:200,headers:{'Content-Type':'application/json'}}));}");
            sb.append("return origFetch.apply(this,arguments);};}");
            sb.append("if(window.XMLHttpRequest&&XMLHttpRequest.prototype){");
            sb.append("var origOpen=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(m,u){");
            sb.append("this.__wrtcBlocked=__wrtcRe.test(String(u||''));return origOpen.apply(this,arguments);};");
            sb.append("var origSend=XMLHttpRequest.prototype.send;XMLHttpRequest.prototype.send=function(){");
            sb.append("if(this.__wrtcBlocked){try{this.abort();}catch(e){}return;}return origSend.apply(this,arguments);};}");

            sb.append("if(window.HTMLImageElement&&HTMLImageElement.prototype){");
            sb.append("var imgDesc=Object.getOwnPropertyDescriptor(HTMLImageElement.prototype,'src');");
            sb.append("if(imgDesc&&imgDesc.set){Object.defineProperty(HTMLImageElement.prototype,'src',{configurable:true,");
            sb.append("get:function(){return imgDesc.get?imgDesc.get.call(this):'';},");
            sb.append("set:function(v){if(__wrtcRe.test(String(v||'')))return;return imgDesc.set.call(this,v);}});}}");
            sb.append("}catch(e){}");
        }

        sb.append("return 'injected';})();");
        return sb.toString();
    }
}
