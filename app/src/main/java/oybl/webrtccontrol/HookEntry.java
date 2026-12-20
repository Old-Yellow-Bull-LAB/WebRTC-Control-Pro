package oybl.webrtccontrol;

import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XSharedPreferences;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;
import java.util.HashSet;
import java.util.Set;

public class HookEntry implements IXposedHookLoadPackage{
    private static final String SELF_PKG = "oybl.webrtccontrol";
    private static final String PREF_NAME = "webrtc_control";

    @Override
    public void handleLoadPackage(LoadPackageParam lpparam) throws Throwable{
        if (lpparam == null || lpparam.packageName == null) return;

        if (SELF_PKG.equals(lpparam.packageName)){
            try{
                Class<?> mainCls = XposedHelpers.findClass(
                    SELF_PKG + ".MainActivity",
                    lpparam.classLoader
                );
                XposedHelpers.setStaticBooleanField(mainCls, "sXposedActivated", true);
                XposedHelpers.findAndHookMethod(
                    mainCls,
                    "isModuleActivated",
                    XC_MethodReplacement.returnConstant(true)
                );
                XposedBridge.log("WebrtcControl self-check activated");
            }catch (Throwable t){
                XposedBridge.log("WebrtcControl self-check failed: " + t.getMessage());
            }
            return;
        }

        boolean selectionEnabled = false;
        boolean hookWebRtcIp = true;
        boolean hookBlockStun = false;
        boolean hookMediaDevices = true;
        boolean hookNetworkInterface = true;
        boolean hookWifiInfo = true;
        boolean hookNetworkEgress = true;
        boolean hookDnsEgress = true;
        boolean hookBlockProxyDetect = true;
        Set<String> targets = new HashSet<String>();

        try{
            XSharedPreferences prefs = new XSharedPreferences(SELF_PKG, PREF_NAME);
            prefs.makeWorldReadable();
            prefs.reload();

            selectionEnabled = prefs.getBoolean("selection_enabled", true);
            hookWebRtcIp = prefs.getBoolean("hook_webrtc_ip", true);
            hookBlockStun = prefs.getBoolean("hook_block_stun", false);
            hookMediaDevices = prefs.getBoolean("hook_media_devices", true);
            hookNetworkInterface = prefs.getBoolean("hook_network_interface", true);
            hookWifiInfo = prefs.getBoolean("hook_wifi_info", true);
            hookNetworkEgress = prefs.getBoolean("hook_network_egress", true);
            hookDnsEgress = prefs.getBoolean("hook_dns_egress", true);
            hookBlockProxyDetect = prefs.getBoolean("hook_block_proxy_detect", true);

            String rawTargets = prefs.getString("targets", "");
            if (rawTargets != null && !rawTargets.isEmpty()){
                String[] parts = rawTargets.split("\\n");
                for (String p : parts){
                    String trimmed = p.trim();
                    if (!trimmed.isEmpty()){
                        targets.add(trimmed);
                    }
                }
            }
            XposedBridge.log("WebrtcControl prefs [" + lpparam.packageName + "] enabled="
                + selectionEnabled + " targets=" + targets.size()
                + " contains=" + targets.contains(lpparam.packageName));
        }catch (Throwable t){
            XposedBridge.log("WebrtcControl prefs load error: " + t.getMessage());
            return;
        }

        if (!selectionEnabled){
            return;
        }
        if (targets.isEmpty() || !targets.contains(lpparam.packageName)){
            return;
        }
        if (!hookWebRtcIp && !hookBlockStun && !hookMediaDevices
                && !hookNetworkInterface && !hookWifiInfo
                && !hookNetworkEgress && !hookDnsEgress && !hookBlockProxyDetect){
            return;
        }

        applyHooks(lpparam, hookWebRtcIp, hookBlockStun, hookMediaDevices,
            hookNetworkInterface, hookWifiInfo, hookNetworkEgress, hookDnsEgress, hookBlockProxyDetect);
    }

    private void applyHooks(LoadPackageParam lpparam,
                            boolean hookWebRtcIp,
                            boolean hookBlockStun,
                            boolean hookMediaDevices,
                            boolean hookNetworkInterface,
                            boolean hookWifiInfo,
                            boolean hookNetworkEgress,
                            boolean hookDnsEgress,
                            boolean hookBlockProxyDetect){
        XposedBridge.log("WebrtcControl active in: " + lpparam.packageName
            + " [rtc=" + hookWebRtcIp
            + ", stun=" + hookBlockStun
            + ", media=" + hookMediaDevices
            + ", net=" + hookNetworkInterface
            + ", wifi=" + hookWifiInfo
            + ", egress=" + hookNetworkEgress
            + ", dns=" + hookDnsEgress + ", proxy=" + hookBlockProxyDetect + "]");

        AppCapsuleHook.install();
        NetworkHook.install(lpparam, hookNetworkInterface, hookWifiInfo, hookNetworkEgress, hookDnsEgress);
        NativeWebRtcHook.install(lpparam, hookWebRtcIp);
        WebViewWebRtcHook.install(lpparam, hookWebRtcIp, hookBlockStun, hookMediaDevices, hookNetworkEgress, hookDnsEgress, hookBlockProxyDetect);
    }
}
