package oybl.webrtccontrol;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;
import java.lang.reflect.Field;

final class NativeWebRtcHook{
    private static final String TAG = "WebrtcControl[RTC]: ";

    private NativeWebRtcHook(){ }

    static void install(LoadPackageParam lpparam, boolean filterLocalIp){
        if (!filterLocalIp || lpparam == null || lpparam.classLoader == null) return;
        hookSessionDescription(lpparam.classLoader);
        hookIceCandidate(lpparam.classLoader);
    }

    private static void hookSessionDescription(ClassLoader cl){
        try{
            Class<?> sdpCls = XposedHelpers.findClassIfExists("org.webrtc.SessionDescription", cl);
            if (sdpCls == null) return;
            XposedBridge.hookAllConstructors(sdpCls, new XC_MethodHook(){
                @Override
                protected void beforeHookedMethod(MethodHookParam param){
                    if (param.args == null) return;
                    for (int i = 0; i < param.args.length; i++){
                        if (param.args[i] instanceof String){
                            String s = (String) param.args[i];
                            if (s.contains("a=candidate:") || s.contains("c=IN IP")){
                                param.args[i] = IpFilter.sanitizeSdp(s);
                            }
                        }
                    }
                }
            });
            XposedBridge.log(TAG + "hooked org.webrtc.SessionDescription");
        }catch (Throwable t){
            XposedBridge.log(TAG + "SessionDescription hook failed: " + t.getMessage());
        }
    }

    private static void hookIceCandidate(ClassLoader cl){
        try{
            Class<?> iceCls = XposedHelpers.findClassIfExists("org.webrtc.IceCandidate", cl);
            if (iceCls == null) return;
            XposedBridge.hookAllConstructors(iceCls, new XC_MethodHook(){
                @Override
                protected void afterHookedMethod(MethodHookParam param){
                    Object self = param.thisObject;
                    if (self == null) return;
                    try{
                        Field sdpField = XposedHelpers.findFieldIfExists(self.getClass(), "sdp");
                        if (sdpField != null){
                            Object val = sdpField.get(self);
                            if (val instanceof String){
                                String s = (String) val;
                                if (IpFilter.candidateContainsPrivateIp(s)){
                                    sdpField.set(self, "");
                                }
                            }
                        }
                    }catch (Throwable ignored){ }
                }
            });
            XposedBridge.log(TAG + "hooked org.webrtc.IceCandidate");
        }catch (Throwable t){
            XposedBridge.log(TAG + "IceCandidate hook failed: " + t.getMessage());
        }
    }
}
