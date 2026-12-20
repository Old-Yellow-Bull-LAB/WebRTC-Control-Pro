package oybl.webrtccontrol;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import java.io.BufferedReader;
import java.io.DataOutputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

final class RootIptablesManager{
    private static final String CHAIN = "WEBRTC_CTRL";
    private static final String DNS_CHAIN = "WEBRTC_DNS";
    private static final String DEFAULT_DNS_V4 = "1.1.1.1";
    private static final String DEFAULT_DNS_V6 = "2606:4700:4700::1111";

    private static final String[] STUN_UDP_PORTS = new String[]{
        "3478", "5349", "8000", "18000", "19302:19309"
    };

    static final class Result{
        final boolean ok;
        final boolean hasRoot;
        final String message;

        Result(boolean ok, boolean hasRoot, String message){
            this.ok = ok;
            this.hasRoot = hasRoot;
            this.message = message;
        }
    }

    private RootIptablesManager(){ }

    static Result checkRoot(){
        Result r = runSu("id");
        boolean root = r.ok && r.message != null && r.message.contains("uid=0");
        if (root){
            return new Result(true, true, "已获取 Root 权限");
        }
        return new Result(false, false, "未获取到 su / Root 权限");
    }

    static Result applyForPackages(PackageManager pm, Set<String> packageNames){
        Result root = checkRoot();
        if (!root.hasRoot){
            return root;
        }

        List<Integer> uids = new ArrayList<Integer>();
        if (packageNames != null){
            for (String pkg : packageNames){
                try{
                    ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                    if (ai != null && ai.uid > 0 && !uids.contains(ai.uid)){
                        uids.add(ai.uid);
                    }
                }catch (Throwable ignored){ }
            }
        }

        if (uids.isEmpty()){
            return new Result(false, true, "请先在“目标应用”中选择 Chrome / Chromium 或其他目标应用");
        }

        StringBuilder cmd = new StringBuilder();
        appendChainCommands(cmd, "iptables", uids);
        appendChainCommands(cmd, "ip6tables", uids);

        Result exec = runSu(cmd.toString());
        if (exec.ok){
            return new Result(true, true, "已为 " + uids.size() + " 个应用应用 iptables STUN 拦截规则（链 " + CHAIN + "）");
        }
        return new Result(false, true, "规则写入失败：" + exec.message);
    }

    static Result clearRules(){
        Result root = checkRoot();
        if (!root.hasRoot){
            return root;
        }
        StringBuilder cmd = new StringBuilder();
        appendClearCommands(cmd, "iptables");
        appendClearCommands(cmd, "ip6tables");
        appendClearDnsCommands(cmd, "iptables");
        appendClearDnsCommands(cmd, "ip6tables");
        Result exec = runSu(cmd.toString());
        if (exec.ok){
            return new Result(true, true, "已清除 " + CHAIN + " 规则");
        }
        return new Result(false, true, "清除失败：" + exec.message);
    }

    static boolean isRuleChainPresent(){
        Result r = runSu("iptables -n -L " + CHAIN + " 2>/dev/null | grep -q DROP");
        return r.ok;
    }

    static Result applyGlobalDnsRedirect(){
        Result root = checkRoot();
        if (!root.hasRoot) return root;
        StringBuilder cmd = new StringBuilder();
        appendGlobalDnsCommands(cmd, "iptables", DEFAULT_DNS_V4 + ":53", "127.0.0.0/8");
        appendGlobalDnsCommands(cmd, "ip6tables", "[" + DEFAULT_DNS_V6 + "]:53", "::1/128");
        Result exec = runSu(cmd.toString());
        if (exec.ok){
            return new Result(true, true, "已强制劫持全局DNS53端口至1.1.1.1");
        }
        return new Result(false, true, "DNS规则写入失败：" + exec.message);
    }

    static Result clearGlobalDnsRedirect(){
        Result root = checkRoot();
        if (!root.hasRoot) return root;
        StringBuilder cmd = new StringBuilder();
        appendClearDnsCommands(cmd, "iptables");
        appendClearDnsCommands(cmd, "ip6tables");
        Result exec = runSu(cmd.toString());
        if (exec.ok){
            return new Result(true, true, "已清除全局DNS劫持规则");
        }
        return new Result(false, true, "清除DNS规则失败：" + exec.message);
    }

    private static void appendClearDnsCommands(StringBuilder cmd, String bin){
        cmd.append(bin).append(" -t nat -D OUTPUT -j ").append(DNS_CHAIN).append(" 2>/dev/null || true\n");
        cmd.append(bin).append(" -t nat -F ").append(DNS_CHAIN).append(" 2>/dev/null || true\n");
        cmd.append(bin).append(" -t nat -X ").append(DNS_CHAIN).append(" 2>/dev/null || true\n");
    }

    private static void appendGlobalDnsCommands(StringBuilder cmd, String bin, String dest, String loopback){
        appendClearDnsCommands(cmd, bin);
        cmd.append("if command -v ").append(bin).append(" >/dev/null 2>&1; then\n");
        cmd.append("  ").append(bin).append(" -t nat -N ").append(DNS_CHAIN).append(" 2>/dev/null || true\n");
        cmd.append("  ").append(bin).append(" -t nat -A ").append(DNS_CHAIN).append(" -d ").append(loopback).append(" -j RETURN 2>/dev/null || true\n");
        cmd.append("  ").append(bin).append(" -t nat -A ").append(DNS_CHAIN).append(" -p udp --dport 53 -j DNAT --to-destination ").append(dest).append(" 2>/dev/null || true\n");
        cmd.append("  ").append(bin).append(" -t nat -A ").append(DNS_CHAIN).append(" -p tcp --dport 53 -j DNAT --to-destination ").append(dest).append(" 2>/dev/null || true\n");
        cmd.append("  ").append(bin).append(" -t nat -I OUTPUT 1 -j ").append(DNS_CHAIN).append(" 2>/dev/null || true\n");
        cmd.append("fi\n");
    }

    static Result setPrivateDns(String host){
        Result root = checkRoot();
        if (!root.hasRoot) return root;
        String clean = host == null ? "" : host.trim();
        if (clean.isEmpty() || !clean.matches("[A-Za-z0-9.-]+")){
            return new Result(false, true, "DNS域名格式不正确");
        }
        String cmd = "settings put global private_dns_mode hostname\n"
            + "settings put global private_dns_specifier " + clean + "\n";
        Result exec = runSu(cmd);
        if (exec.ok){
            Result nat = applyGlobalDnsRedirect();
            if (nat.ok){
                return new Result(true, true, "已应用私人DNS：" + clean + "，并强制劫持全部DNS53端口");
            }
            return new Result(true, true, "已应用私人DNS：" + clean + "（" + nat.message + "）");
        }
        return new Result(false, true, "设置失败：" + exec.message);
    }

    static Result resetPrivateDns(){
        Result root = checkRoot();
        if (!root.hasRoot) return root;
        clearGlobalDnsRedirect();
        String cmd = "settings put global private_dns_mode opportunistic\n"
            + "settings delete global private_dns_specifier 2>/dev/null || true\n";
        Result exec = runSu(cmd);
        if (exec.ok){
            return new Result(true, true, "已恢复系统默认DNS");
        }
        return new Result(false, true, "恢复失败：" + exec.message);
    }

    static String readCurrentPrivateDns(){
        Result r = runSu("settings get global private_dns_mode; settings get global private_dns_specifier");
        if (!r.ok || r.message == null) return "";
        return r.message.trim();
    }

    private static void appendClearCommands(StringBuilder cmd, String bin){
        cmd.append(bin).append(" -D OUTPUT -j ").append(CHAIN).append(" 2>/dev/null || true\n");
        cmd.append(bin).append(" -F ").append(CHAIN).append(" 2>/dev/null || true\n");
        cmd.append(bin).append(" -X ").append(CHAIN).append(" 2>/dev/null || true\n");
    }

    private static void appendChainCommands(StringBuilder cmd, String bin, List<Integer> uids){
        appendClearCommands(cmd, bin);
        cmd.append("if command -v ").append(bin).append(" >/dev/null 2>&1; then\n");
        cmd.append("  ").append(bin).append(" -N ").append(CHAIN).append(" 2>/dev/null || true\n");
        for (Integer uid : uids){
            for (String port : STUN_UDP_PORTS){
                cmd.append("  ").append(bin).append(" -A ").append(CHAIN)
                   .append(" -m owner --uid-owner ").append(uid)
                   .append(" -p udp --dport ").append(port)
                   .append(" -j DROP\n");
                cmd.append("  ").append(bin).append(" -A ").append(CHAIN)
                   .append(" -m owner --uid-owner ").append(uid)
                   .append(" -p tcp --dport ").append(port)
                   .append(" -j DROP\n");
            }
        }
        cmd.append("  ").append(bin).append(" -I OUTPUT 1 -j ").append(CHAIN).append("\n");
        cmd.append("fi\n");
    }

    private static Result runSu(String script){
        Process process = null;
        DataOutputStream os = null;
        BufferedReader reader = null;
        BufferedReader errReader = null;
        try{
            process = Runtime.getRuntime().exec("su");
            os = new DataOutputStream(process.getOutputStream());
            os.writeBytes(script + "\nexit\n");
            os.flush();

            StringBuilder out = new StringBuilder();
            reader = new BufferedReader(new InputStreamReader(process.getInputStream()));
            String line;
            while ((line = reader.readLine()) != null){
                if (out.length() > 0) out.append('\n');
                out.append(line);
            }

            StringBuilder err = new StringBuilder();
            errReader = new BufferedReader(new InputStreamReader(process.getErrorStream()));
            while ((line = errReader.readLine()) != null){
                if (err.length() > 0) err.append('\n');
                err.append(line);
            }

            int code = process.waitFor();
            String text = out.length() > 0 ? out.toString() : err.toString();
            return new Result(code == 0, code == 0, text.trim());
        }catch (Throwable t){
            return new Result(false, false, t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
        }finally{
            try{ if (os != null) os.close(); }catch (Throwable ignored){ }
            try{ if (reader != null) reader.close(); }catch (Throwable ignored){ }
            try{ if (errReader != null) errReader.close(); }catch (Throwable ignored){ }
            if (process != null){
                try{ process.destroy(); }catch (Throwable ignored){ }
            }
        }
    }
}
