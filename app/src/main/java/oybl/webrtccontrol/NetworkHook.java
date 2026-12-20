package oybl.webrtccontrol;

import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.NetworkCapabilities;
import android.net.RouteInfo;
import android.net.DhcpInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XC_MethodReplacement;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage.LoadPackageParam;
import java.net.InetAddress;
import java.net.InterfaceAddress;
import java.net.NetworkInterface;
import java.net.UnknownHostException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

final class NetworkHook{
    private static final String TAG = "WebrtcControl[Net]: ";

    private NetworkHook(){ }

    static void install(LoadPackageParam lpparam,
                        boolean hookNetworkInterface,
                        boolean hookWifi,
                        boolean hookNetworkEgress,
                        boolean hookDnsEgress){
        if (hookNetworkInterface){
            hookNetworkInterfaceApis();
            hookLinkAddresses();
        }
        if (hookWifi){
            hookWifiInfo();
        }
        if (hookNetworkEgress){
            hookNetworkEgressApis();
        }
        if (hookDnsEgress){
            hookDnsEgressApis();
        }
    }

    private static boolean isTunnelName(String name){
        if (name == null) return false;
        String n = name.toLowerCase(Locale.ROOT);
        return n.startsWith("tun")
            || n.startsWith("tap")
            || n.startsWith("ppp")
            || n.startsWith("wg")
            || n.startsWith("pptp")
            || n.startsWith("l2tp")
            || n.startsWith("ipsec");
    }

    private static void hookNetworkInterfaceApis(){
        try{
            XposedHelpers.findAndHookMethod(
                NetworkInterface.class,
                "getHardwareAddress",
                XC_MethodReplacement.returnConstant(null)
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "getHardwareAddress hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                NetworkInterface.class,
                "getInetAddresses",
                new XC_MethodHook(){
                    @Override
                    @SuppressWarnings("unchecked")
                    protected void afterHookedMethod(MethodHookParam param){
                        Enumeration<InetAddress> original = (Enumeration<InetAddress>) param.getResult();
                        if (original == null) return;
                        List<InetAddress> filtered = new ArrayList<InetAddress>();
                        while (original.hasMoreElements()){
                            InetAddress addr = original.nextElement();
                            if (addr != null && !IpFilter.isPrivateOrReserved(addr)){
                                filtered.add(addr);
                            }
                        }
                        param.setResult(Collections.enumeration(filtered));
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "getInetAddresses hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                NetworkInterface.class,
                "getInterfaceAddresses",
                new XC_MethodHook(){
                    @Override
                    @SuppressWarnings("unchecked")
                    protected void afterHookedMethod(MethodHookParam param){
                        List<InterfaceAddress> original = (List<InterfaceAddress>) param.getResult();
                        if (original == null) return;
                        List<InterfaceAddress> filtered = new ArrayList<InterfaceAddress>();
                        for (InterfaceAddress ia : original){
                            if (ia != null && ia.getAddress() != null
                                    && !IpFilter.isPrivateOrReserved(ia.getAddress())){
                                filtered.add(ia);
                            }
                        }
                        param.setResult(filtered);
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "getInterfaceAddresses hook failed: " + t.getMessage());
        }
    }

    private static void hookLinkAddresses(){
        try{
            XposedHelpers.findAndHookMethod(
                LinkProperties.class,
                "getLinkAddresses",
                new XC_MethodHook(){
                    @Override
                    @SuppressWarnings("unchecked")
                    protected void afterHookedMethod(MethodHookParam param){
                        List<LinkAddress> original = (List<LinkAddress>) param.getResult();
                        if (original == null) return;
                        List<LinkAddress> filtered = new ArrayList<LinkAddress>();
                        for (LinkAddress la : original){
                            if (la != null && la.getAddress() != null
                                    && !IpFilter.isPrivateOrReserved(la.getAddress())){
                                filtered.add(la);
                            }
                        }
                        param.setResult(filtered);
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "LinkProperties.getLinkAddresses hook failed: " + t.getMessage());
        }
    }

    private static void hookNetworkEgressApis(){

        try{
            XposedHelpers.findAndHookMethod(
                NetworkInterface.class,
                "getNetworkInterfaces",
                new XC_MethodHook(){
                    @Override
                    @SuppressWarnings("unchecked")
                    protected void afterHookedMethod(MethodHookParam param){
                        Enumeration<NetworkInterface> original = (Enumeration<NetworkInterface>) param.getResult();
                        if (original == null) return;
                        List<NetworkInterface> filtered = new ArrayList<NetworkInterface>();
                        while (original.hasMoreElements()){
                            NetworkInterface ni = original.nextElement();
                            if (ni != null && !isTunnelName(ni.getName())){
                                filtered.add(ni);
                            }
                        }
                        param.setResult(Collections.enumeration(filtered));
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "getNetworkInterfaces hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                NetworkInterface.class,
                "isVirtual",
                XC_MethodReplacement.returnConstant(false)
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "isVirtual hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                LinkProperties.class,
                "getInterfaceName",
                XC_MethodReplacement.returnConstant(null)
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "LinkProperties.getInterfaceName hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                LinkProperties.class,
                "getRoutes",
                new XC_MethodHook(){
                    @Override
                    @SuppressWarnings("unchecked")
                    protected void afterHookedMethod(MethodHookParam param){
                        List<RouteInfo> original = (List<RouteInfo>) param.getResult();
                        if (original == null) return;
                        param.setResult(new ArrayList<RouteInfo>());
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "LinkProperties.getRoutes hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                NetworkCapabilities.class,
                "hasTransport",
                int.class,
                new XC_MethodHook(){
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param){
                        int transport = ((Integer) param.args[0]).intValue();
                        if (transport == NetworkCapabilities.TRANSPORT_VPN){
                            param.setResult(false);
                        }
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "NetworkCapabilities.hasTransport hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                NetworkCapabilities.class,
                "hasCapability",
                int.class,
                new XC_MethodHook(){
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param){
                        int cap = ((Integer) param.args[0]).intValue();
                        if (cap == NetworkCapabilities.NET_CAPABILITY_NOT_VPN){
                            param.setResult(true);
                        }
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "NetworkCapabilities.hasCapability hook failed: " + t.getMessage());
        }
    }

    private static boolean isBlockedProbeHost(String host){
        if (host == null || host.isEmpty()) return false;
        String h = host.toLowerCase(Locale.ROOT);
        if (h.contains("browserleaks.net")
                || h.contains("surfsharkdns.com")
                || h.contains("fastly.net")
                || h.contains("fastlylb.net")
                || h.contains("dns.mobileproxy.space")
                || h.contains("dnsleaktest.com")
                || h.contains("ipleak.net")
                || h.contains("bash.ws")
                || h.contains("necaptcha.nosdn.127.net")
                || h.contains("perfops.byte-test.com")
                || h.contains("dns.ai110.cc")
                || h.contains("edge.ai110.cc")
                || h.contains("api4.ipify.org")
                || h.contains("api6.ipify.org")
                || h.contains("api-ipv6.ip.sb")
                || h.contains("ipv6.icanhazip.com")
                || h.contains("v6.ident.me")){
            return true;
        }

        return h.startsWith("dns4.") || h.startsWith("dns6.")
            || h.contains(".dns4.") || h.contains(".dns6.")
            || h.matches("^[0-9]+-[0-9a-f]{12,}\\..+");
    }

    private static void hookDnsEgressApis(){

        XC_MethodHook dnsResolveHook = new XC_MethodHook(){
            @Override
            protected void beforeHookedMethod(MethodHookParam param){
                if (param.args == null || param.args.length == 0) return;
                if (param.args[0] instanceof String){
                    String host = (String) param.args[0];
                    if (isBlockedProbeHost(host)){
                        XposedBridge.log(TAG + "blocked DNS lookup: " + host);
                        param.setThrowable(new UnknownHostException("Blocked by WebrtcControl"));
                    }
                }
            }
        };
        try{
            XposedHelpers.findAndHookMethod(InetAddress.class, "getAllByName", String.class, dnsResolveHook);
        }catch (Throwable t){
            XposedBridge.log(TAG + "InetAddress.getAllByName hook failed: " + t.getMessage());
        }
        try{
            XposedHelpers.findAndHookMethod(InetAddress.class, "getByName", String.class, dnsResolveHook);
        }catch (Throwable t){
            XposedBridge.log(TAG + "InetAddress.getByName hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                LinkProperties.class,
                "getDnsServers",
                new XC_MethodHook(){
                    @Override
                    protected void afterHookedMethod(MethodHookParam param){
                        List<InetAddress> forced = new ArrayList<InetAddress>();
                        try{
                            forced.add(InetAddress.getByAddress(new byte[]{ 1, 1, 1, 1 }));
                            forced.add(InetAddress.getByAddress(new byte[]{ 1, 0, 0, 1 }));
                        }catch (Throwable ignored){ }
                        param.setResult(forced);
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "LinkProperties.getDnsServers hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                WifiManager.class,
                "getDhcpInfo",
                new XC_MethodHook(){
                    @Override
                    protected void afterHookedMethod(MethodHookParam param){
                        Object res = param.getResult();
                        if (res instanceof DhcpInfo){
                            DhcpInfo info = (DhcpInfo) res;
                            info.dns1 = 0x01010101;
                            info.dns2 = 0x01000001;
                            param.setResult(info);
                        }
                    }
                }
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "WifiManager.getDhcpInfo hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                LinkProperties.class,
                "getDomains",
                XC_MethodReplacement.returnConstant(null)
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "LinkProperties.getDomains hook failed: " + t.getMessage());
        }

        if (Build.VERSION.SDK_INT >= 28){
            try{
                XposedHelpers.findAndHookMethod(
                    LinkProperties.class,
                    "isPrivateDnsActive",
                    XC_MethodReplacement.returnConstant(false)
                );
            }catch (Throwable t){
                XposedBridge.log(TAG + "LinkProperties.isPrivateDnsActive hook failed: " + t.getMessage());
            }

            try{
                XposedHelpers.findAndHookMethod(
                    LinkProperties.class,
                    "getPrivateDnsServerName",
                    XC_MethodReplacement.returnConstant(null)
                );
            }catch (Throwable t){
                XposedBridge.log(TAG + "LinkProperties.getPrivateDnsServerName hook failed: " + t.getMessage());
            }
        }
    }

    private static void hookWifiInfo(){
        try{
            XposedHelpers.findAndHookMethod(
                WifiInfo.class,
                "getIpAddress",
                XC_MethodReplacement.returnConstant(0)
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "WifiInfo.getIpAddress hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                WifiInfo.class,
                "getMacAddress",
                XC_MethodReplacement.returnConstant("02:00:00:00:00:00")
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "WifiInfo.getMacAddress hook failed: " + t.getMessage());
        }

        try{
            XposedHelpers.findAndHookMethod(
                WifiInfo.class,
                "getBSSID",
                XC_MethodReplacement.returnConstant("02:00:00:00:00:00")
            );
        }catch (Throwable t){
            XposedBridge.log(TAG + "WifiInfo.getBSSID hook failed: " + t.getMessage());
        }
    }
}
