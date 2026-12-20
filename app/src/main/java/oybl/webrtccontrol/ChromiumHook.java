package oybl.webrtccontrol;

import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.util.Locale;

final class ChromiumHook{
    private static final String TAG = "WebrtcControl[Cr]: ";

    private ChromiumHook(){ }

    static boolean isKnownChromiumPackage(String pkg){
        if (pkg == null) return false;
        String p = pkg.toLowerCase(Locale.ROOT);
        return p.equals("com.android.chrome")
            || p.startsWith("com.chrome.")
            || p.equals("com.microsoft.emmx")
            || p.startsWith("com.brave.browser")
            || p.startsWith("com.opera.")
            || p.startsWith("com.vivaldi.")
            || p.startsWith("com.kiwibrowser.");
    }

    static void install(LoadPackageParam lpparam,
                        boolean hookWifi,
                        boolean hookNetworkEgress,
                        boolean hookDnsEgress){
        if (lpparam == null || lpparam.classLoader == null) return;
        if (!hookWifi && !hookNetworkEgress && !hookDnsEgress) return;

        ClassLoader cl = lpparam.classLoader;
        boolean known = isKnownChromiumPackage(lpparam.packageName);

        int hookedCount = hookAndroidNetworkLibrary(cl, hookWifi, hookDnsEgress);
        hookedCount += hookNetworkChangeNotifier(cl, hookNetworkEgress);

        if (known || hookedCount > 0){
            XposedBridge.log(TAG + lpparam.packageName + " hooked " + hookedCount + " Chromium bridge methods");
        }
    }

    private static int hookAndroidNetworkLibrary(ClassLoader cl,
                                                 final boolean hookWifi,
                                                 final boolean hookDnsEgress){
        int count = 0;
        Class<?> libCls = XposedHelpers.findClassIfExists("org.chromium.net.AndroidNetworkLibrary", cl);
        if (libCls == null) return 0;

        Method[] methods;
        try{
            methods = libCls.getDeclaredMethods();
        }catch (Throwable t){
            return 0;
        }

        for (Method m : methods){
            final String name = m.getName();
            try{
                if (hookWifi && "getWifiSSID".equals(name)){
                    XposedBridge.hookMethod(m, new XC_MethodHook(){
                        @Override
                        protected void afterHookedMethod(MethodHookParam param){
                            param.setResult("");
                        }
                    });
                    count++;
                }else if (hookDnsEgress && "getDnsServers".equals(name)){
                    XposedBridge.hookMethod(m, new XC_MethodHook(){
                        @Override
                        protected void afterHookedMethod(MethodHookParam param){
                            Object cur = param.getResult();
                            if (cur instanceof byte[][]){
                                param.setResult(new byte[][]{
                                    new byte[]{ 1, 1, 1, 1 },
                                    new byte[]{ 1, 0, 0, 1 }
                                });
                            }else if (cur instanceof String[]){
                                param.setResult(new String[]{ "1.1.1.1", "1.0.0.1" });
                            }else if (cur instanceof InetAddress[]){
                                try{
                                    param.setResult(new InetAddress[]{
                                        InetAddress.getByAddress(new byte[]{ 1, 1, 1, 1 }),
                                        InetAddress.getByAddress(new byte[]{ 1, 0, 0, 1 })
                                    });
                                }catch (Throwable ignored){ }
                            }
                        }
                    });
                    count++;
                }else if (hookDnsEgress && "getIsUsingPrivateDns".equals(name)){
                    XposedBridge.hookMethod(m, new XC_MethodHook(){
                        @Override
                        protected void afterHookedMethod(MethodHookParam param){
                            param.setResult(Boolean.TRUE);
                        }
                    });
                    count++;
                }else if (hookDnsEgress && "getPrivateDnsServerName".equals(name)){
                    XposedBridge.hookMethod(m, new XC_MethodHook(){
                        @Override
                        protected void afterHookedMethod(MethodHookParam param){
                            param.setResult("1dot1dot1dot1.cloudflare-dns.com");
                        }
                    });
                    count++;
                }else if (hookWifi && "getSimOperator".equals(name)){
                    XposedBridge.hookMethod(m, new XC_MethodHook(){
                        @Override
                        protected void afterHookedMethod(MethodHookParam param){
                            param.setResult("");
                        }
                    });
                    count++;
                }
            }catch (Throwable ignored){ }
        }
        return count;
    }

    private static int hookNetworkChangeNotifier(ClassLoader cl, boolean hookNetworkEgress){
        if (!hookNetworkEgress) return 0;
        int count = 0;

        Class<?> ncnCls = XposedHelpers.findClassIfExists("org.chromium.net.NetworkChangeNotifier", cl);
        if (ncnCls != null){
            try{
                XposedBridge.hookAllMethods(ncnCls, "getCurrentConnectionType", new XC_MethodHook(){
                    @Override
                    protected void afterHookedMethod(MethodHookParam param){
                        Object res = param.getResult();
                        if (res instanceof Integer){

                            int val = ((Integer) res).intValue();
                            if (val == 7  || val == 0 ){
                                param.setResult(2 );
                            }
                        }
                    }
                });
                count++;
            }catch (Throwable ignored){ }
        }

        return count;
    }
}
