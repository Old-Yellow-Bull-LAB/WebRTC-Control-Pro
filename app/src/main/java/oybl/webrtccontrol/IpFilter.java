package oybl.webrtccontrol;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class IpFilter{
    private static final Pattern CANDIDATE_IP_PATTERN = Pattern.compile(
        "\\b(?:(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\.){3}(?:25[0-5]|2[0-4]\\d|1\\d\\d|[1-9]?\\d)\\b"
    );

    private IpFilter(){ }

    static boolean isPrivateOrReserved(InetAddress addr){
        if (addr == null) return false;
        if (addr.isLoopbackAddress()
                || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress()
                || addr.isAnyLocalAddress()
                || addr.isMulticastAddress()){
            return true;
        }
        byte[] b = addr.getAddress();
        if (addr instanceof Inet4Address && b.length == 4){
            int o0 = b[0] & 0xFF;
            int o1 = b[1] & 0xFF;
            int o2 = b[2] & 0xFF;
            if (o0 == 0 || o0 == 10 || o0 == 127) return true;
            if (o0 == 100 && o1 >= 64 && o1 <= 127) return true;
            if (o0 == 169 && o1 == 254) return true;
            if (o0 == 172 && o1 >= 16 && o1 <= 31) return true;
            if (o0 == 192 && o1 == 0 && (o2 == 0 || o2 == 2)) return true;
            if (o0 == 192 && o1 == 31 && o2 == 196) return true;
            if (o0 == 192 && o1 == 52 && o2 == 193) return true;
            if (o0 == 192 && o1 == 88 && o2 == 99) return true;
            if (o0 == 192 && o1 == 168) return true;
            if (o0 == 192 && o1 == 175 && o2 == 48) return true;
            if (o0 == 198 && (o1 == 18 || o1 == 19)) return true;
            if (o0 == 198 && o1 == 51 && o2 == 100) return true;
            if (o0 == 203 && o1 == 0 && o2 == 113) return true;
            if (o0 >= 224) return true;
            return false;
        }
        if (addr instanceof Inet6Address && b.length == 16){
            int first = b[0] & 0xFF;

            if ((first & 0xFE) == 0xFC) return true;
            if (first == 0xFE && ((b[1] & 0xC0) == 0x80 || (b[1] & 0xC0) == 0xC0)) return true;
            if (first == 0xFF) return true;

            if (b[0] == 0x20 && b[1] == 0x01 && b[2] == 0x0d && (b[3] & 0xFF) == 0xb8) return true;
            return false;
        }
        return false;
    }

    static boolean isPrivateIpString(String ip){
        if (ip == null) return false;
        String s = ip.trim().toLowerCase(Locale.ROOT);
        if (s.isEmpty()) return false;
        if (s.startsWith("[") && s.endsWith("]")){
            s = s.substring(1, s.length() - 1);
        }
        int pct = s.indexOf('%');
        if (pct > 0) s = s.substring(0, pct);
        if (s.endsWith(".local")) return true;
        try{
            return isPrivateOrReserved(InetAddress.getByName(s));
        }catch (Throwable ignored){
            return false;
        }
    }

    static boolean candidateContainsPrivateIp(String candidateLine){
        if (candidateLine == null || candidateLine.isEmpty()) return false;
        String lower = candidateLine.toLowerCase(Locale.ROOT);
        if (lower.contains(".local")) return true;
        if (lower.contains(" typ host ")) return true;
        Matcher m = CANDIDATE_IP_PATTERN.matcher(candidateLine);
        while (m.find()){
            if (isPrivateIpString(m.group())){
                return true;
            }
        }

        String[] parts = candidateLine.split("\\s+");
        for (String p : parts){
            if (p.indexOf(':') >= 0 && !p.startsWith("a=") && isPrivateIpString(p)){
                return true;
            }
        }
        return false;
    }

    static String sanitizeSdp(String sdp){
        if (sdp == null || sdp.isEmpty()) return sdp;
        String sep = sdp.contains("\r\n") ? "\r\n" : "\n";
        String[] lines = sdp.split("\\r?\\n", -1);
        StringBuilder out = new StringBuilder(sdp.length());
        for (int i = 0; i < lines.length; i++){
            String line = lines[i];
            if (line.startsWith("a=candidate:") && candidateContainsPrivateIp(line)){
                continue;
            }
            if (line.startsWith("c=IN IP4 ")){
                String ip = line.substring("c=IN IP4 ".length()).trim();
                if (isPrivateIpString(ip)){
                    line = "c=IN IP4 0.0.0.0";
                }
            }else if (line.startsWith("c=IN IP6 ")){
                String ip = line.substring("c=IN IP6 ".length()).trim();
                if (isPrivateIpString(ip)){
                    line = "c=IN IP6 ::";
                }
            }
            if (out.length() > 0) out.append(sep);
            out.append(line);
        }
        return out.toString();
    }
}
