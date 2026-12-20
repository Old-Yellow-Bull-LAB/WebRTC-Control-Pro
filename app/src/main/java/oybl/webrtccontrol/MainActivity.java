package oybl.webrtccontrol;

import android.animation.ArgbEvaluator;
import android.animation.ValueAnimator;
import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.*;
import android.os.*;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.*;
import android.view.animation.DecelerateInterpolator;
import android.widget.*;
import java.net.*;
import java.util.*;

public class MainActivity extends Activity{
    private static final String PREF = "webrtc_control";
    private static final String KEY = "targets";
    private static final String KEY_ENABLED = "selection_enabled";
    private static final String KEY_DNS_HOST = "private_dns_host";
    private static final String DEFAULT_DNS_HOST = "1dot1dot1dot1.cloudflare-dns.com";

    private final int bg = Color.rgb(13, 13, 17);
    private final int panel = Color.rgb(28, 28, 33);
    private final int elevated = Color.rgb(38, 38, 45);
    private final int stroke = Color.rgb(46, 46, 54);
    private final int white = Color.rgb(245, 245, 247);
    private final int muted = Color.rgb(142, 142, 147);
    private final int accent = Color.rgb(52, 130, 255);
    private final int dangerBg = Color.rgb(46, 27, 30);
    private final int dangerText = Color.rgb(255, 90, 95);
    private final int okBg = Color.rgb(18, 44, 29);
    private final int okText = Color.rgb(52, 199, 89);
    private final int warnBg = Color.rgb(44, 31, 18);
    private final int warnText = Color.rgb(255, 159, 10);

    private final Set<String> selected = new LinkedHashSet<String>();
    private LinearLayout root, content;
    private LinearLayout statusCard;
    private TextView statusBadge, statusTitle, statusNote, network, chosen;
    private TextView rootBadge, rootNote;
    private TextView dnsBadge, dnsNote;
    private EditText dnsInput;
    private final Map<String, MiuiSwitch> policySwitches = new HashMap<String, MiuiSwitch>();
    private final Map<String, Boolean> policyDefaults = new HashMap<String, Boolean>();
    private SharedPreferences prefs;

    public static volatile boolean sXposedActivated = false;

    public static boolean isModuleActivated(){
        return sXposedActivated;
    }

    private boolean hasXposedInitAsset(){
        java.io.InputStream is = null;
        try{
            is = getAssets().open("xposed_init");
            return true;
        }catch (Throwable ignored){
            return false;
        }finally{
            if (is != null){
                try{ is.close(); }catch (Throwable ignored){ }
            }
        }
    }

    private static final class AppItem{
        final String label;
        final String pkg;
        final String lowerLabel;
        final String lowerPkg;
        final ApplicationInfo info;
        final boolean isSystem;
        Drawable icon;
        boolean iconLoaded;

        AppItem(String label, String pkg, ApplicationInfo info){
            this.label = label;
            this.pkg = pkg;
            this.lowerLabel = label.toLowerCase(Locale.ROOT);
            this.lowerPkg = pkg.toLowerCase(Locale.ROOT);
            this.info = info;
            this.isSystem = info != null && (info.flags & ApplicationInfo.FLAG_SYSTEM) != 0;
        }
    }

    private static final class ViewHolder{
        ImageView icon;
        TextView name;
        TextView pkg;
        MiuiCircleCheck check;
    }

    private static final class MiuiCircleCheck extends View{
        private final Paint circlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint checkPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path = new android.graphics.Path();
        private final int offColor = Color.rgb(58, 58, 66);
        private final int onColor = Color.rgb(52, 130, 255);
        private boolean checked;

        MiuiCircleCheck(Context context){
            super(context);
            circlePaint.setStyle(Paint.Style.FILL);
            checkPaint.setStyle(Paint.Style.STROKE);
            checkPaint.setColor(Color.WHITE);
            checkPaint.setStrokeCap(Paint.Cap.ROUND);
            checkPaint.setStrokeJoin(Paint.Join.ROUND);
        }

        boolean isChecked(){
            return checked;
        }

        void setChecked(boolean value){
            if (this.checked != value){
                this.checked = value;
                invalidate();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec){
            float d = getResources().getDisplayMetrics().density;
            int size = (int) (24 * d + 0.5f);
            setMeasuredDimension(resolveSize(size, widthMeasureSpec), resolveSize(size, heightMeasureSpec));
        }

        @Override
        protected void onDraw(Canvas canvas){
            float w = getWidth();
            float h = getHeight();
            float cx = w / 2f;
            float cy = h / 2f;
            float r = Math.min(w, h) / 2f;
            circlePaint.setColor(checked ? onColor : offColor);
            canvas.drawCircle(cx, cy, r, circlePaint);

            if (checked){
                float d = getResources().getDisplayMetrics().density;
                checkPaint.setStrokeWidth(2.3f * d);
                path.reset();
                path.moveTo(cx - r * 0.42f, cy + r * 0.03f);
                path.lineTo(cx - r * 0.12f, cy + r * 0.34f);
                path.lineTo(cx + r * 0.44f, cy - r * 0.28f);
                canvas.drawPath(path, checkPaint);
            }
        }
    }

    private static final class MiuiSwitch extends View{
        public interface OnCheckedChangeListener{
            void onCheckedChanged(MiuiSwitch view, boolean isChecked);
        }

        private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF trackRect = new RectF();
        private final ArgbEvaluator argb = new ArgbEvaluator();
        private final int offColor = Color.rgb(58, 58, 66);
        private final int onColor = Color.rgb(52, 130, 255);
        private boolean checked;
        private float progress;
        private ValueAnimator animator;
        private OnCheckedChangeListener listener;

        MiuiSwitch(Context context){
            super(context);
            thumbPaint.setColor(Color.WHITE);
            setClickable(true);
            setFocusable(true);
            setOnClickListener(new OnClickListener(){
                @Override
                public void onClick(View v){
                    setChecked(!checked, true);
                    if (listener != null){
                        listener.onCheckedChanged(MiuiSwitch.this, checked);
                    }
                }
            });
        }

        void setOnCheckedChangeListener(OnCheckedChangeListener l){
            this.listener = l;
        }

        boolean isChecked(){
            return checked;
        }

        void setChecked(boolean value, boolean animate){
            if (this.checked == value && (!animate || (animator != null && animator.isRunning()))){
                return;
            }
            this.checked = value;
            float target = value ? 1f : 0f;
            if (animator != null){
                animator.cancel();
            }
            if (animate){
                animator = ValueAnimator.ofFloat(progress, target);
                animator.setDuration(180);
                animator.setInterpolator(new DecelerateInterpolator());
                animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener(){
                    @Override
                    public void onAnimationUpdate(ValueAnimator a){
                        progress = (Float) a.getAnimatedValue();
                        invalidate();
                    }
                });
                animator.start();
            }else{
                progress = target;
                invalidate();
            }
        }

        @Override
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec){
            float d = getResources().getDisplayMetrics().density;
            int w = (int) (50 * d + 0.5f);
            int h = (int) (28 * d + 0.5f);
            setMeasuredDimension(
                resolveSize(w, widthMeasureSpec),
                resolveSize(h, heightMeasureSpec)
            );
        }

        @Override
        protected void onDraw(Canvas canvas){
            float w = getWidth();
            float h = getHeight();
            float r = h / 2f;
            trackRect.set(0f, 0f, w, h);
            trackPaint.setColor((Integer) argb.evaluate(progress, offColor, onColor));
            canvas.drawRoundRect(trackRect, r, r, trackPaint);

            float pad = h * 0.11f;
            float thumbR = (h - pad * 2f) / 2f;
            float minCx = pad + thumbR;
            float maxCx = w - pad - thumbR;
            float cx = minCx + (maxCx - minCx) * progress;
            float cy = h / 2f;
            canvas.drawCircle(cx, cy, thumbR, thumbPaint);
        }
    }

    @Override
    public void onCreate(Bundle b){
        super.onCreate(b);
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT);
        applyTransparentWhiteBars();
        try{
            prefs = getSharedPreferences(PREF, MODE_WORLD_READABLE);
        }catch (SecurityException ignored){
            prefs = getSharedPreferences(PREF, MODE_PRIVATE);
        }
        String saved = prefs.getString(KEY, "");
        if (!saved.isEmpty()){
            for (String part : saved.split("\\n")){
                String pkg = part.trim();
                if (!pkg.isEmpty()) selected.add(pkg);
            }
        }
        buildUi();
    }

    @Override
    protected void onResume(){
        super.onResume();
        applyTransparentWhiteBars();
        updateModuleStatus();
        updateChosen();
    }

    private void applyTransparentWhiteBars(){
        Window window = getWindow();
        window.clearFlags(
            WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS |
            WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION
        );
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        window.setStatusBarColor(Color.TRANSPARENT);
        window.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29){
            window.setStatusBarContrastEnforced(false);
            window.setNavigationBarContrastEnforced(false);
        }
        View decor = window.getDecorView();
        decor.setSystemUiVisibility(
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE |
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN |
            View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        );
        if (Build.VERSION.SDK_INT >= 30){
            WindowInsetsController controller = window.getInsetsController();
            if (controller != null){
                controller.setSystemBarsAppearance(
                    0,
                    WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS |
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                );
            }
        }
    }

    private GradientDrawable shape(int color, int radius){
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    private GradientDrawable outlinedShape(int color, int borderColor, int radius){
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        d.setStroke(dp(1), borderColor);
        return d;
    }

    private int dp(float v){
        return (int) (v * getResources().getDisplayMetrics().density + 0.5f);
    }

    private TextView text(String s, int size, int color, boolean bold){
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return t;
    }

    private LinearLayout column(){
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout row(){
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    private void pad(View v, int h, int vert){
        v.setPadding(dp(h), dp(vert), dp(h), dp(vert));
    }

    private void card(LinearLayout parent, View child){
        child.setBackground(shape(panel, 20));
        pad(child, 18, 16);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.bottomMargin = dp(12);
        parent.addView(child, p);
    }

    private void buildUi(){
        root = column();
        root.setBackgroundColor(bg);
        final ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        content = column();
        final int baseH = dp(18);
        final int baseTop = dp(20);
        final int baseBottom = dp(24);
        content.setPadding(baseH, baseTop, baseH, baseBottom);
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener(){
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets){
                int top = insets.getSystemWindowInsetTop();
                int bottom = insets.getSystemWindowInsetBottom();
                int left = insets.getSystemWindowInsetLeft();
                int right = insets.getSystemWindowInsetRight();
                int extraBottom = bottom;
                boolean imeVisible = false;
                if (Build.VERSION.SDK_INT >= 30){
                    int ime = insets.getInsets(WindowInsets.Type.ime()).bottom;
                    int nav = insets.getInsets(WindowInsets.Type.systemBars()).bottom;
                    extraBottom = Math.max(ime, nav);
                    imeVisible = ime > nav;
                }else{
                    imeVisible = bottom > dp(80);
                }
                content.setPadding(baseH + left, baseTop + top, baseH + right, baseBottom + extraBottom);
                if (imeVisible){
                    scroll.postDelayed(new Runnable(){
                        @Override
                        public void run(){
                            scroll.smoothScrollTo(0, content.getHeight());
                        }
                    }, 80);
                }
                return insets;
            }
        });
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        setContentView(root);
        root.requestApplyInsets();

        TextView title = text("WebRTC Control Pro", 30, white, false);
        content.addView(title, new LinearLayout.LayoutParams(-1, -2));
        TextView subtitle = text("V1.0.1", 13, muted, false);
        LinearLayout.LayoutParams sm = new LinearLayout.LayoutParams(-1, -2);
        sm.topMargin = dp(4);
        sm.bottomMargin = dp(20);
        content.addView(subtitle, sm);

        statusCard = column();
        LinearLayout statusHeader = row();
        statusTitle = text("LSPosed状态", 16, white, true);
        statusHeader.addView(statusTitle, new LinearLayout.LayoutParams(0, -2, 1));
        statusBadge = text("检测中", 11, muted, true);
        statusBadge.setPadding(dp(10), dp(4), dp(10), dp(4));
        statusHeader.addView(statusBadge);
        statusCard.addView(statusHeader);

        statusNote = text("", 12, muted, false);
        statusNote.setLineSpacing(dp(2), 1.0f);
        LinearLayout.LayoutParams snp = new LinearLayout.LayoutParams(-1, -2);
        snp.topMargin = dp(10);
        statusCard.addView(statusNote, snp);

        LinearLayout.LayoutParams scp = new LinearLayout.LayoutParams(-1, -2);
        scp.bottomMargin = dp(12);
        content.addView(statusCard, scp);
        updateModuleStatus();

        LinearLayout apps = column();
        LinearLayout appsHeader = row();
        appsHeader.addView(text("目标应用", 16, white, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView apiBadge = text("API82", 11, white, true);
        apiBadge.setBackground(shape(accent, 999));
        apiBadge.setPadding(dp(10), dp(3), dp(10), dp(3));
        appsHeader.addView(apiBadge);
        apps.addView(appsHeader);

        chosen = text("", 13, muted, false);
        chosen.setLineSpacing(dp(2), 1.0f);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(-1, -2);
        cp.topMargin = dp(10);
        apps.addView(chosen, cp);

        Button choose = pillButton("选择应用", accent, white);
        choose.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                showApps();
            }
        });
        LinearLayout.LayoutParams bp = new LinearLayout.LayoutParams(-1, dp(46));
        bp.topMargin = dp(14);
        apps.addView(choose, bp);
        TextView scopeTip = text("提示：请在LSPosed作用域中同步勾选目标应用。", 11, muted, false);
        scopeTip.setLineSpacing(dp(2), 1.0f);
        LinearLayout.LayoutParams stp = new LinearLayout.LayoutParams(-1, -2);
        stp.topMargin = dp(8);
        apps.addView(scopeTip, stp);
        card(content, apps);

        LinearLayout policy = column();
        policy.addView(text("防护策略", 16, white, true));
        TextView policySub = text("修改后强行停止目标应用并重新打开即可生效", 11, muted, false);
        LinearLayout.LayoutParams psp = new LinearLayout.LayoutParams(-1, -2);
        psp.topMargin = dp(4);
        psp.bottomMargin = dp(10);
        policy.addView(policySub, psp);

        addToggleRow(policy, "过滤WebRTC本地IP", "拦截候选地址与SDP内网信息", "hook_webrtc_ip", true);
        addToggleRow(policy, "拦截STUN服务器探测", "清空iceServers（可能影响实时通话）", "hook_block_stun", false);
        addToggleRow(policy, "隐藏媒体设备枚举", "屏蔽enumerateDevices设备列表", "hook_media_devices", true);
        addToggleRow(policy, "过滤网卡地址与MAC", "屏蔽NetworkInterface与LinkProperties", "hook_network_interface", true);
        addToggleRow(policy, "隐藏Wi-FiIP与MAC", "屏蔽WifiInfoIP/MAC/BSSID", "hook_wifi_info", true);
        addToggleRow(policy, "网络出口防检测", "隐藏VPN/隧道网卡、出口接口名与路由", "hook_network_egress", true);
        addToggleRow(policy, "DNS请求出口防检测", "屏蔽DNS服务器、搜索域与PrivateDNS", "hook_dns_egress", true);
        addToggleRow(policy, "阻止网页代理检测", "拦截IPPures/ipinfo/ipapi等检测接口", "hook_block_proxy_detect", true);
        card(content, policy);

        LinearLayout rootCard = column();
        LinearLayout rootHeader = row();
        rootHeader.addView(text("Root/iptables规则", 16, white, true), new LinearLayout.LayoutParams(0, -2, 1));
        rootBadge = text("待检测", 11, white, true);
        rootBadge.setBackground(shape(elevated, 999));
        rootBadge.setPadding(dp(10), dp(3), dp(10), dp(3));
        rootHeader.addView(rootBadge);
        rootCard.addView(rootHeader);

        rootNote = text("用于拦截Chrome/Chromium等应用的出站STUN端口（3478、5349、8000、18000、19302-19309），按目标应用UID生效。", 12, muted, false);
        rootNote.setLineSpacing(dp(2), 1.0f);
        LinearLayout.LayoutParams rnp = new LinearLayout.LayoutParams(-1, -2);
        rnp.topMargin = dp(10);
        rootCard.addView(rootNote, rnp);

        LinearLayout rootBtns = row();
        Button applyRoot = pillButton("检查并应用", accent, white);
        Button clearRoot = pillButton("清除规则", elevated, white);
        LinearLayout.LayoutParams arp = new LinearLayout.LayoutParams(0, dp(44), 1);
        arp.rightMargin = dp(10);
        rootBtns.addView(applyRoot, arp);
        rootBtns.addView(clearRoot, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams rbp = new LinearLayout.LayoutParams(-1, -2);
        rbp.topMargin = dp(12);
        rootCard.addView(rootBtns, rbp);

        applyRoot.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                runApplyIptables();
            }
        });
        clearRoot.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                runClearIptables();
            }
        });
        card(content, rootCard);
        refreshRootBadgeAsync();

        LinearLayout net = column();
        net.addView(text("IP地址与网卡信息", 16, white, true));
        network = text(readNetworkInfo(), 12, muted, false);
        network.setTypeface(Typeface.MONOSPACE);
        network.setLineSpacing(dp(2), 1.0f);
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(-1, -2);
        np.topMargin = dp(10);
        net.addView(network, np);
        card(content, net);

        LinearLayout dnsCard = column();
        LinearLayout dnsHeader = row();
        dnsHeader.addView(text("私人DNS设置", 16, white, true), new LinearLayout.LayoutParams(0, -2, 1));
        dnsBadge = text("Cloudflare", 11, white, true);
        dnsBadge.setBackground(shape(accent, 999));
        dnsBadge.setPadding(dp(10), dp(3), dp(10), dp(3));
        dnsHeader.addView(dnsBadge);
        dnsCard.addView(dnsHeader);

        dnsNote = text("默认使用Cloudflare加密DNS（DoT），通过su写入系统私人DNS。", 12, muted, false);
        dnsNote.setLineSpacing(dp(2), 1.0f);
        LinearLayout.LayoutParams dnp = new LinearLayout.LayoutParams(-1, -2);
        dnp.topMargin = dp(8);
        dnsCard.addView(dnsNote, dnp);

        dnsInput = new EditText(this);
        dnsInput.setSingleLine(true);
        dnsInput.setTextSize(13);
        dnsInput.setTextColor(white);
        dnsInput.setHintTextColor(muted);
        dnsInput.setHint(DEFAULT_DNS_HOST);
        dnsInput.setText(prefs.getString(KEY_DNS_HOST, DEFAULT_DNS_HOST));
        dnsInput.setPadding(dp(14), 0, dp(14), 0);
        dnsInput.setBackground(shape(elevated, 999));
        dnsInput.setHighlightColor(Color.argb(90, 52, 130, 255));
        if (Build.VERSION.SDK_INT >= 29){
            GradientDrawable dc = new GradientDrawable();
            dc.setColor(accent);
            dc.setSize(dp(2), dp(16));
            dnsInput.setTextCursorDrawable(dc);
            dnsInput.setTextSelectHandle(new ColorDrawable(Color.TRANSPARENT));
            dnsInput.setTextSelectHandleLeft(new ColorDrawable(Color.TRANSPARENT));
            dnsInput.setTextSelectHandleRight(new ColorDrawable(Color.TRANSPARENT));
        }
        LinearLayout.LayoutParams dip = new LinearLayout.LayoutParams(-1, dp(42));
        dip.topMargin = dp(10);
        dnsInput.setOnFocusChangeListener(new View.OnFocusChangeListener(){
            @Override
            public void onFocusChange(View v, boolean hasFocus){
                if (hasFocus){
                    scroll.postDelayed(new Runnable(){
                        @Override
                        public void run(){
                            scroll.smoothScrollTo(0, content.getHeight());
                        }
                    }, 180);
                }
            }
        });
        dnsInput.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                scroll.postDelayed(new Runnable(){
                    @Override
                    public void run(){
                        scroll.smoothScrollTo(0, content.getHeight());
                    }
                }, 180);
            }
        });
        dnsCard.addView(dnsInput, dip);

        LinearLayout dnsBtns = row();
        Button applyDns = pillButton("应用DNS", accent, white);
        Button resetDns = pillButton("恢复默认", elevated, white);
        LinearLayout.LayoutParams adp = new LinearLayout.LayoutParams(0, dp(44), 1);
        adp.rightMargin = dp(10);
        dnsBtns.addView(applyDns, adp);
        dnsBtns.addView(resetDns, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams dbp = new LinearLayout.LayoutParams(-1, -2);
        dbp.topMargin = dp(12);
        dnsCard.addView(dnsBtns, dbp);

        applyDns.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                runApplyPrivateDns();
            }
        });
        resetDns.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                runResetPrivateDns();
            }
        });
        card(content, dnsCard);

        Button restore = pillButton("一键还原所有设置", dangerBg, dangerText);
        restore.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                showRestoreDialog();
            }
        });
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(-1, dp(48));
        rp.topMargin = dp(4);
        content.addView(restore, rp);

        TextView footerText = text("Powered By OYBL", 12, muted, false);
        footerText.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams ftp = new LinearLayout.LayoutParams(-1, -2);
        ftp.topMargin = dp(20);
        ftp.bottomMargin = dp(4);
        content.addView(footerText, ftp);

        updateChosen();
    }

    private void updateModuleStatus(){
        if (statusCard == null) return;
        boolean active = isModuleActivated();
        if (active){
            statusCard.setBackground(shape(okBg, 20));
            pad(statusCard, 18, 16);
            statusBadge.setText(R.string.xposed_activated);
            statusBadge.setTextColor(Color.WHITE);
            statusBadge.setBackground(shape(okText, 999));
            statusNote.setText("LSPosed模块自检通过");
            statusNote.setTextColor(Color.rgb(190, 235, 205));
        }else{
            statusCard.setBackground(shape(warnBg, 20));
            pad(statusCard, 18, 16);
            statusBadge.setText(R.string.xposed_unactivated);
            statusBadge.setTextColor(Color.WHITE);
            statusBadge.setBackground(shape(warnText, 999));
            String assetTip = hasXposedInitAsset()
                ? "LSPosed不可用"
                : "软件包已损坏";
            statusNote.setText(assetTip);
            statusNote.setTextColor(Color.rgb(235, 205, 175));
        }
    }

    private Button pillButton(String s, int bgColor, int textColor){
        Button b = new Button(this);
        b.setText(s);
        b.setTextSize(15);
        b.setTextColor(textColor);
        b.setAllCaps(false);
        b.setStateListAnimator(null);
        b.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        b.setBackground(shape(bgColor, 999));
        return b;
    }

    private void refreshRootBadgeAsync(){
        new Thread(new Runnable(){
            @Override
            public void run(){
                final RootIptablesManager.Result check = RootIptablesManager.checkRoot();
                final boolean active = check.hasRoot && RootIptablesManager.isRuleChainPresent();
                runOnUiThread(new Runnable(){
                    @Override
                    public void run(){
                        if (isFinishing() || rootBadge == null) return;
                        if (Build.VERSION.SDK_INT >= 17 && isDestroyed()) return;
                        if (!check.hasRoot){
                            rootBadge.setText("无Root");
                            rootBadge.setBackground(shape(warnText, 999));
                        }else if (active){
                            rootBadge.setText("规则已生效");
                            rootBadge.setBackground(shape(okText, 999));
                        }else{
                            rootBadge.setText("Root可用");
                            rootBadge.setBackground(shape(accent, 999));
                        }
                    }
                });
            }
        }).start();
    }

    private void runApplyIptables(){
        final Set<String> snapshot = new LinkedHashSet<String>(selected);
        if (rootBadge != null){
            rootBadge.setText("执行中");
            rootBadge.setBackground(shape(elevated, 999));
        }
        new Thread(new Runnable(){
            @Override
            public void run(){
                final RootIptablesManager.Result res =
                    RootIptablesManager.applyForPackages(getPackageManager(), snapshot);
                runOnUiThread(new Runnable(){
                    @Override
                    public void run(){
                        if (isFinishing() || rootBadge == null) return;
                        if (Build.VERSION.SDK_INT >= 17 && isDestroyed()) return;
                        rootNote.setText(res.message);
                        if (!res.hasRoot){
                            rootBadge.setText("无Root");
                            rootBadge.setBackground(shape(warnText, 999));
                        }else if (res.ok){
                            rootBadge.setText("规则已生效");
                            rootBadge.setBackground(shape(okText, 999));
                        }else{
                            rootBadge.setText("未应用");
                            rootBadge.setBackground(shape(warnText, 999));
                        }
                    }
                });
            }
        }).start();
    }

    private void runClearIptables(){
        new Thread(new Runnable(){
            @Override
            public void run(){
                final RootIptablesManager.Result res = RootIptablesManager.clearRules();
                runOnUiThread(new Runnable(){
                    @Override
                    public void run(){
                        if (isFinishing() || rootBadge == null) return;
                        if (Build.VERSION.SDK_INT >= 17 && isDestroyed()) return;
                        rootNote.setText(res.message);
                        if (!res.hasRoot){
                            rootBadge.setText("无Root");
                            rootBadge.setBackground(shape(warnText, 999));
                        }else if (res.ok){
                            rootBadge.setText("Root可用");
                            rootBadge.setBackground(shape(accent, 999));
                        }
                    }
                });
            }
        }).start();
    }

    private void runApplyPrivateDns(){
        final String host = dnsInput == null ? DEFAULT_DNS_HOST : dnsInput.getText().toString().trim();
        final String finalHost = host.isEmpty() ? DEFAULT_DNS_HOST : host;
        if (dnsInput != null && host.isEmpty()) dnsInput.setText(DEFAULT_DNS_HOST);
        prefs.edit().putString(KEY_DNS_HOST, finalHost).commit();
        if (dnsBadge != null){
            dnsBadge.setText("执行中");
            dnsBadge.setBackground(shape(elevated, 999));
        }
        new Thread(new Runnable(){
            @Override
            public void run(){
                final RootIptablesManager.Result res = RootIptablesManager.setPrivateDns(finalHost);
                runOnUiThread(new Runnable(){
                    @Override
                    public void run(){
                        if (isFinishing() || dnsBadge == null) return;
                        if (Build.VERSION.SDK_INT >= 17 && isDestroyed()) return;
                        dnsNote.setText(res.message);
                        if (!res.hasRoot){
                            dnsBadge.setText("无Root");
                            dnsBadge.setBackground(shape(warnText, 999));
                        }else if (res.ok){
                            dnsBadge.setText("已应用");
                            dnsBadge.setBackground(shape(okText, 999));
                        }else{
                            dnsBadge.setText("失败");
                            dnsBadge.setBackground(shape(warnText, 999));
                        }
                    }
                });
            }
        }).start();
    }

    private void runResetPrivateDns(){
        new Thread(new Runnable(){
            @Override
            public void run(){
                final RootIptablesManager.Result res = RootIptablesManager.resetPrivateDns();
                runOnUiThread(new Runnable(){
                    @Override
                    public void run(){
                        if (isFinishing() || dnsBadge == null) return;
                        if (Build.VERSION.SDK_INT >= 17 && isDestroyed()) return;
                        dnsNote.setText(res.message);
                        if (!res.hasRoot){
                            dnsBadge.setText("无Root");
                            dnsBadge.setBackground(shape(warnText, 999));
                        }else if (res.ok){
                            dnsBadge.setText("默认");
                            dnsBadge.setBackground(shape(accent, 999));
                        }
                    }
                });
            }
        }).start();
    }

    private void addToggleRow(LinearLayout parent, String titleText, String descText, final String key, boolean defaultVal){
        LinearLayout line = row();
        line.setPadding(0, dp(9), 0, dp(9));

        LinearLayout labels = column();
        labels.addView(text(titleText, 14, white, false));
        TextView desc = text(descText, 11, muted, false);
        LinearLayout.LayoutParams dpLp = new LinearLayout.LayoutParams(-1, -2);
        dpLp.topMargin = dp(2);
        labels.addView(desc, dpLp);
        line.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));

        final MiuiSwitch sw = new MiuiSwitch(this);
        sw.setChecked(prefs.getBoolean(key, defaultVal), false);
        policySwitches.put(key, sw);
        policyDefaults.put(key, defaultVal);
        line.addView(sw);

        sw.setOnCheckedChangeListener(new MiuiSwitch.OnCheckedChangeListener(){
            @Override
            public void onCheckedChanged(MiuiSwitch view, boolean checked){
                prefs.edit().putBoolean(key, checked).apply();
            }
        });
        line.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                boolean next = !sw.isChecked();
                sw.setChecked(next, true);
                prefs.edit().putBoolean(key, next).apply();
            }
        });
        parent.addView(line);
    }

    private void showRestoreDialog(){
        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout box = column();
        box.setBackground(outlinedShape(panel, stroke, 24));
        pad(box, 22, 22);

        TextView t = text("还原设置", 19, white, true);
        t.setGravity(Gravity.CENTER);
        box.addView(t);

        TextView msg = text("清除目标应用列表、停止注入、还原防护开关并清除WEBRTC_CTRL规则。", 13, muted, false);
        msg.setGravity(Gravity.CENTER);
        msg.setLineSpacing(dp(3), 1.0f);
        LinearLayout.LayoutParams mp = new LinearLayout.LayoutParams(-1, -2);
        mp.topMargin = dp(12);
        mp.bottomMargin = dp(20);
        box.addView(msg, mp);

        LinearLayout actions = row();
        Button cancel = pillButton("取消", elevated, white);
        Button confirm = pillButton("还原", dangerBg, dangerText);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(44), 1);
        lp.rightMargin = dp(10);
        actions.addView(cancel, lp);
        actions.addView(confirm, new LinearLayout.LayoutParams(0, dp(44), 1));
        box.addView(actions);

        cancel.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                dialog.dismiss();
            }
        });
        confirm.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                selected.clear();
                SharedPreferences.Editor ed = prefs.edit();
                ed.putString(KEY, "");
                ed.putBoolean(KEY_ENABLED, false);
                for (Map.Entry<String, Boolean> entry : policyDefaults.entrySet()){
                    ed.putBoolean(entry.getKey(), entry.getValue());
                    MiuiSwitch sw = policySwitches.get(entry.getKey());
                    if (sw != null) sw.setChecked(entry.getValue(), true);
                }
                ed.commit();
                updateChosen();
                runClearIptables();
                runResetPrivateDns();
                dialog.dismiss();
            }
        });

        dialog.setContentView(box);
        dialog.show();
        Window w = dialog.getWindow();
        if (w != null){
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = getResources().getDisplayMetrics().widthPixels * 84 / 100;
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
    }

    private List<AppItem> loadInstalledApps(PackageManager pm){
        String selfPkg = getPackageName();
        Map<String, ApplicationInfo> found = new LinkedHashMap<String, ApplicationInfo>();

        try{
            List<ApplicationInfo> all = pm.getInstalledApplications(0);
            if (all != null){
                for (ApplicationInfo ai : all){
                    if (ai != null && ai.packageName != null && !ai.packageName.equals(selfPkg)){
                        found.put(ai.packageName, ai);
                    }
                }
            }
        }catch (Throwable ignored){ }

        if (found.isEmpty()){
            try{
                Intent launcher = new Intent(Intent.ACTION_MAIN);
                launcher.addCategory(Intent.CATEGORY_LAUNCHER);
                List<ResolveInfo> resolved = pm.queryIntentActivities(launcher, 0);
                if (resolved != null){
                    for (ResolveInfo ri : resolved){
                        if (ri != null && ri.activityInfo != null && ri.activityInfo.applicationInfo != null){
                            ApplicationInfo ai = ri.activityInfo.applicationInfo;
                            if (ai.packageName != null && !ai.packageName.equals(selfPkg)){
                                found.put(ai.packageName, ai);
                            }
                        }
                    }
                }
            }catch (Throwable ignored){ }
        }

        List<AppItem> items = new ArrayList<AppItem>(found.size());
        for (ApplicationInfo ai : found.values()){
            String label;
            try{
                CharSequence cs = pm.getApplicationLabel(ai);
                label = (cs == null || cs.length() == 0) ? ai.packageName : cs.toString();
            }catch (Throwable t){
                label = ai.packageName;
            }
            items.add(new AppItem(label, ai.packageName, ai));
        }

        Collections.sort(items, new Comparator<AppItem>(){
            @Override
            public int compare(AppItem a, AppItem b){
                int c = a.lowerLabel.compareTo(b.lowerLabel);
                return c != 0 ? c : a.lowerPkg.compareTo(b.lowerPkg);
            }
        });
        return items;
    }

    private void showApps(){
        final PackageManager pm = getPackageManager();

        final Dialog dialog = new Dialog(this);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout page = column();
        page.setBackground(outlinedShape(bg, stroke, 24));
        page.setPadding(dp(16), dp(18), dp(16), dp(14));

        LinearLayout header = row();
        TextView heading = text("选择目标应用", 22, white, false);
        header.addView(heading, new LinearLayout.LayoutParams(0, -2, 1));
        final TextView count = text("已选" + selected.size(), 12, white, true);
        count.setBackground(shape(elevated, 999));
        count.setPadding(dp(10), dp(4), dp(10), dp(4));
        header.addView(count);
        page.addView(header);

        LinearLayout switchCard = row();
        switchCard.setBackground(shape(panel, 18));
        switchCard.setPadding(dp(16), dp(12), dp(16), dp(12));
        TextView switchLabel = text("启用目标应用选择", 15, white, true);
        switchCard.addView(switchLabel, new LinearLayout.LayoutParams(0, -2, 1));
        final MiuiSwitch enabledSwitch = new MiuiSwitch(this);
        enabledSwitch.setChecked(prefs.getBoolean(KEY_ENABLED, true), false);
        switchCard.addView(enabledSwitch);
        LinearLayout.LayoutParams switchCardParams = new LinearLayout.LayoutParams(-1, -2);
        switchCardParams.topMargin = dp(12);
        page.addView(switchCard, switchCardParams);

        switchCard.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                boolean next = !enabledSwitch.isChecked();
                enabledSwitch.setChecked(next, true);
                prefs.edit().putBoolean(KEY_ENABLED, next).apply();
            }
        });

        final EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setTextSize(14);
        search.setHint("搜索应用名称或包名");
        search.setHintTextColor(muted);
        search.setTextColor(white);
        search.setPadding(dp(16), 0, dp(16), 0);
        search.setBackground(shape(panel, 999));
        search.setHighlightColor(Color.argb(90, 52, 130, 255));
        if (Build.VERSION.SDK_INT >= 29){
            GradientDrawable cursor = new GradientDrawable();
            cursor.setColor(accent);
            cursor.setSize(dp(2), dp(18));
            search.setTextCursorDrawable(cursor);
            search.setTextSelectHandle(new ColorDrawable(Color.TRANSPARENT));
            search.setTextSelectHandleLeft(new ColorDrawable(Color.TRANSPARENT));
            search.setTextSelectHandleRight(new ColorDrawable(Color.TRANSPARENT));
        }
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(-1, dp(44));
        searchParams.topMargin = dp(10);
        searchParams.bottomMargin = dp(10);
        page.addView(search, searchParams);

        final TextView tip = text("正在加载应用列表...", 13, muted, false);
        tip.setGravity(Gravity.CENTER);
        tip.setPadding(dp(12), dp(28), dp(12), dp(28));
        page.addView(tip, new LinearLayout.LayoutParams(-1, -2));

        final ListView listView = new ListView(this);
        listView.setDivider(new ColorDrawable(Color.TRANSPARENT));
        listView.setDividerHeight(dp(8));
        listView.setSelector(new ColorDrawable(Color.TRANSPARENT));
        listView.setVerticalScrollBarEnabled(false);
        listView.setVisibility(View.GONE);
        page.addView(listView, new LinearLayout.LayoutParams(-1, 0, 1));

        final List<AppItem> allItems = new ArrayList<AppItem>();
        final List<AppItem> filteredItems = new ArrayList<AppItem>();
        final Runnable[] applyFilterRef = new Runnable[1];

        final Runnable updateCount = new Runnable(){
            @Override
            public void run(){
                count.setText("已选" + selected.size());
            }
        };

        final BaseAdapter adapter = new BaseAdapter(){
            @Override
            public int getCount(){
                return filteredItems.size();
            }

            @Override
            public Object getItem(int position){
                return filteredItems.get(position);
            }

            @Override
            public long getItemId(int position){
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent){
                final ViewHolder holder;
                LinearLayout itemLayout;
                if (convertView == null){
                    itemLayout = row();
                    itemLayout.setBackground(shape(panel, 18));
                    itemLayout.setPadding(dp(12), dp(10), dp(12), dp(10));
                    itemLayout.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);

                    ImageView icon = new ImageView(MainActivity.this);
                    LinearLayout.LayoutParams ip = new LinearLayout.LayoutParams(dp(42), dp(42));
                    ip.rightMargin = dp(12);
                    itemLayout.addView(icon, ip);

                    LinearLayout names = column();
                    TextView nameView = text("", 15, white, true);
                    nameView.setSingleLine(true);
                    nameView.setEllipsize(TextUtils.TruncateAt.END);
                    TextView pkgView = text("", 11, muted, false);
                    pkgView.setSingleLine(true);
                    pkgView.setEllipsize(TextUtils.TruncateAt.END);
                    names.addView(nameView);
                    names.addView(pkgView);
                    itemLayout.addView(names, new LinearLayout.LayoutParams(0, -2, 1));

                    MiuiCircleCheck check = new MiuiCircleCheck(MainActivity.this);
                    LinearLayout.LayoutParams ckLp = new LinearLayout.LayoutParams(dp(24), dp(24));
                    ckLp.leftMargin = dp(10);
                    itemLayout.addView(check, ckLp);

                    holder = new ViewHolder();
                    holder.icon = icon;
                    holder.name = nameView;
                    holder.pkg = pkgView;
                    holder.check = check;
                    itemLayout.setTag(holder);
                }else{
                    itemLayout = (LinearLayout) convertView;
                    holder = (ViewHolder) itemLayout.getTag();
                }

                final AppItem app = filteredItems.get(position);
                holder.name.setText(app.label);
                holder.pkg.setText(app.isSystem ? app.pkg + "·系统应用" : app.pkg);
                if (!app.iconLoaded){
                    try{
                        app.icon = pm.getApplicationIcon(app.info);
                    }catch (Throwable ignored){
                        app.icon = null;
                    }
                    app.iconLoaded = true;
                }
                if (app.icon != null){
                    holder.icon.setImageDrawable(app.icon);
                }else{
                    holder.icon.setImageResource(android.R.drawable.sym_def_app_icon);
                }

                holder.check.setChecked(selected.contains(app.pkg));

                View.OnClickListener toggle = new View.OnClickListener(){
                    @Override
                    public void onClick(View v){
                        boolean next;
                        next = !selected.contains(app.pkg);
                        holder.check.setChecked(next);
                        if (next){
                            selected.add(app.pkg);
                            if (!prefs.getBoolean(KEY_ENABLED, true)){
                                prefs.edit().putBoolean(KEY_ENABLED, true).commit();
                            }
                        }else{
                            selected.remove(app.pkg);
                        }
                        saveSelection();
                        updateCount.run();
                        if (applyFilterRef[0] != null) applyFilterRef[0].run();
                    }
                };
                itemLayout.setOnClickListener(toggle);
                holder.check.setOnClickListener(toggle);

                return itemLayout;
            }
        };
        listView.setAdapter(adapter);

        final Runnable applyFilter = applyFilterRef[0] = new Runnable(){
            @Override
            public void run(){
                String q = search.getText().toString().trim().toLowerCase(Locale.ROOT);
                filteredItems.clear();
                for (AppItem item : allItems){
                    if (q.isEmpty() || item.lowerLabel.contains(q) || item.lowerPkg.contains(q)){
                        filteredItems.add(item);
                    }
                }
                Collections.sort(filteredItems, new Comparator<AppItem>(){
                    @Override
                    public int compare(AppItem a, AppItem b){
                        boolean sa = selected.contains(a.pkg);
                        boolean sb = selected.contains(b.pkg);
                        if (sa != sb) return sa ? -1 : 1;
                        int c = a.lowerLabel.compareTo(b.lowerLabel);
                        return c != 0 ? c : a.lowerPkg.compareTo(b.lowerPkg);
                    }
                });
                adapter.notifyDataSetChanged();
                if (allItems.isEmpty()){
                    tip.setText("未读取到可选择的应用，请检查应用列表权限");
                    tip.setVisibility(View.VISIBLE);
                    listView.setVisibility(View.GONE);
                }else if (filteredItems.isEmpty()){
                    tip.setText("未找到匹配的应用");
                    tip.setVisibility(View.VISIBLE);
                    listView.setVisibility(View.GONE);
                }else{
                    tip.setVisibility(View.GONE);
                    listView.setVisibility(View.VISIBLE);
                }
                updateCount.run();
            }
        };

        search.addTextChangedListener(new TextWatcher(){
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a){ }
            @Override public void onTextChanged(CharSequence s, int st, int before, int c){
                if (!allItems.isEmpty()){
                    applyFilter.run();
                }
            }
            @Override public void afterTextChanged(Editable e){ }
        });

        LinearLayout footer = row();
        Button clear = pillButton("清空选择", elevated, white);
        Button done = pillButton("完成", accent, white);
        LinearLayout.LayoutParams fp = new LinearLayout.LayoutParams(0, dp(44), 1);
        fp.rightMargin = dp(10);
        footer.addView(clear, fp);
        footer.addView(done, new LinearLayout.LayoutParams(0, dp(44), 1));
        LinearLayout.LayoutParams footerParams = new LinearLayout.LayoutParams(-1, -2);
        footerParams.topMargin = dp(12);
        page.addView(footer, footerParams);

        clear.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                selected.clear();
                saveSelection();
                adapter.notifyDataSetChanged();
                updateCount.run();
            }
        });
        enabledSwitch.setOnCheckedChangeListener(new MiuiSwitch.OnCheckedChangeListener(){
            @Override
            public void onCheckedChanged(MiuiSwitch view, boolean checked){
                prefs.edit().putBoolean(KEY_ENABLED, checked).apply();
            }
        });
        done.setOnClickListener(new View.OnClickListener(){
            @Override
            public void onClick(View v){
                saveSelection();
                updateChosen();
                dialog.dismiss();
            }
        });
        dialog.setOnDismissListener(new DialogInterface.OnDismissListener(){
            @Override
            public void onDismiss(DialogInterface d){
                saveSelection();
                updateChosen();
            }
        });

        dialog.setContentView(page);
        dialog.show();

        Window window = dialog.getWindow();
        if (window != null){
            window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            int w = getResources().getDisplayMetrics().widthPixels * 92 / 100;
            int h = getResources().getDisplayMetrics().heightPixels * 84 / 100;
            window.setLayout(w, h);
        }

        new Thread(new Runnable(){
            @Override
            public void run(){
                final List<AppItem> loaded = loadInstalledApps(pm);
                runOnUiThread(new Runnable(){
                    @Override
                    public void run(){
                        if (isFinishing() || !dialog.isShowing()) return;
                        if (Build.VERSION.SDK_INT >= 17 && isDestroyed()) return;
                        allItems.clear();
                        allItems.addAll(loaded);
                        applyFilter.run();
                    }
                });
            }
        }).start();
    }

    private void saveSelection(){
        StringBuilder b = new StringBuilder();
        for (String s : selected){
            if (b.length() > 0) b.append('\n');
            b.append(s);
        }
        prefs.edit().putString(KEY, b.toString()).commit();
    }

    private void updateChosen(){
        if (chosen == null) return;
        boolean enabled = prefs.getBoolean(KEY_ENABLED, true);
        if (selected.isEmpty()){
            chosen.setText(enabled ? "尚未选择应用" : "已停用 · 尚未选择应用");
        }else{
            String prefix = enabled ? "已保存" : "已停用 · 已保存 ";
            chosen.setText(prefix + selected.size() + "个应用：\n" + TextUtils.join("\n", selected));
        }
    }

    private String readNetworkInfo(){
        StringBuilder out = new StringBuilder();
        try{
            Enumeration<NetworkInterface> it = NetworkInterface.getNetworkInterfaces();
            while (it != null && it.hasMoreElements()){
                NetworkInterface ni = it.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                out.append(ni.getName()).append("  ")
                   .append(ni.getDisplayName() == null ? "" : ni.getDisplayName()).append('\n');
                byte[] mac = ni.getHardwareAddress();
                if (mac != null){
                    out.append("  MAC: ");
                    for (int i = 0; i < mac.length; i++){
                        if (i > 0) out.append(':');
                        out.append(String.format(Locale.US, "%02X", mac[i]));
                    }
                    out.append('\n');
                }
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()){
                    InetAddress a = addrs.nextElement();
                    out.append("  ").append(a instanceof Inet4Address ? "IPv4: " : "IPv6: ")
                       .append(a.getHostAddress()).append('\n');
                }
            }
        }catch (Exception e){
            out.append("读取失败：").append(e.getClass().getSimpleName());
        }
        ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        Network active = cm == null ? null : cm.getActiveNetwork();
        if (active != null){
            LinkProperties lp = cm.getLinkProperties(active);
            if (lp != null){
                out.append("\nDNS：");
                for (InetAddress dns : lp.getDnsServers()){
                    out.append(dns.getHostAddress()).append("  ");
                }
                out.append("\n路由：");
                for (RouteInfo r : lp.getRoutes()){
                    if (r.getDestination() != null
                            && r.getDestination().getPrefixLength() == 0){
                        out.append(r.getGateway() == null
                                ? "默认"
                                : r.getGateway().getHostAddress());
                    }
                }
            }
        }
        return out.length() == 0 ? "未发现活动网卡" : out.toString();
    }
}
