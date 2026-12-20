package oybl.webrtccontrol;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.XposedHelpers;

final class AppCapsuleHook{
    private static final String TAG = "WebrtcControl[UI]: ";
    private static volatile boolean sShown = false;
    private static volatile boolean sPending = false;

    private AppCapsuleHook(){ }

    static void install(){
        XC_MethodHook lifecycleHook = new XC_MethodHook(){
            @Override
            protected void afterHookedMethod(MethodHookParam param){
                tryShow(param.thisObject);
            }
        };

        XC_MethodHook focusHook = new XC_MethodHook(){
            @Override
            protected void afterHookedMethod(MethodHookParam param){
                if (param.args != null && param.args.length > 0
                        && param.args[0] instanceof Boolean
                        && ((Boolean) param.args[0]).booleanValue()){
                    tryShow(param.thisObject);
                }
            }
        };

        try{
            XposedHelpers.findAndHookMethod(Activity.class, "onResume", lifecycleHook);
        }catch (Throwable t){
            XposedBridge.log(TAG + "Activity.onResume hook failed: " + t.getMessage());
        }
        try{
            XposedHelpers.findAndHookMethod(Activity.class, "onPostResume", lifecycleHook);
        }catch (Throwable t){
            XposedBridge.log(TAG + "Activity.onPostResume hook failed: " + t.getMessage());
        }
        try{
            XposedHelpers.findAndHookMethod(Activity.class, "onWindowFocusChanged", boolean.class, focusHook);
        }catch (Throwable t){
            XposedBridge.log(TAG + "Activity.onWindowFocusChanged hook failed: " + t.getMessage());
        }
    }

    private static void tryShow(Object target){
        if (sShown || sPending) return;
        if (!(target instanceof Activity)) return;
        final Activity activity = (Activity) target;
        if (activity.isFinishing() || activity.isDestroyed()) return;
        if (activity.getWindow() == null || !(activity.getWindow().getDecorView() instanceof FrameLayout)) return;

        sPending = true;
        showCapsule(activity);
    }

    private static void showCapsule(final Activity activity){
        try{
            final FrameLayout root = (FrameLayout) activity.getWindow().getDecorView();
            final float density = activity.getResources().getDisplayMetrics().density;

            final TextView badge = new TextView(activity);
            badge.setText("WebRTC防护已注入");
            badge.setTextSize(12);
            badge.setTextColor(Color.rgb(52, 199, 89));
            badge.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            badge.setClickable(false);
            badge.setFocusable(false);
            badge.setElevation(999f);
            badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);

            int padH = (int) (12 * density + 0.5f);
            int padV = (int) (6 * density + 0.5f);
            badge.setPadding(padH, padV, padH, padV);

            GradientDrawable bg = new GradientDrawable();
            bg.setColor(Color.argb(235, 18, 44, 29));
            bg.setCornerRadius(999 * density);
            bg.setStroke(Math.max(1, (int) (1 * density + 0.5f)), Color.argb(130, 52, 199, 89));
            badge.setBackground(bg);

            final FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END | Gravity.BOTTOM
            );
            lp.rightMargin = (int) (12 * density + 0.5f);
            lp.bottomMargin = (int) (40 * density + 0.5f);

            root.postDelayed(new Runnable(){
                @Override
                public void run(){
                    if (sShown){
                        sPending = false;
                        return;
                    }
                    try{
                        if (activity.isFinishing() || activity.isDestroyed() || !root.isAttachedToWindow()){

                            sPending = false;
                            return;
                        }
                        root.addView(badge, lp);
                        badge.bringToFront();
                        badge.setAlpha(0f);
                        badge.animate().alpha(1f).setDuration(220).start();
                        sShown = true;
                        sPending = false;
                        XposedBridge.log(TAG + "capsule shown in " + activity.getClass().getName());
                        badge.postDelayed(new Runnable(){
                            @Override
                            public void run(){
                                try{
                                    badge.animate().alpha(0f).setDuration(450).withEndAction(new Runnable(){
                                        @Override
                                        public void run(){
                                            try{
                                                if (badge.getParent() instanceof ViewGroup){
                                                    ((ViewGroup) badge.getParent()).removeView(badge);
                                                }
                                            }catch (Throwable ignored){ }
                                        }
                                    }).start();
                                }catch (Throwable ignored){ }
                            }
                        }, 3000);
                    }catch (Throwable ignored){
                        sPending = false;
                    }
                }
            }, 350);
        }catch (Throwable t){
            sPending = false;
            XposedBridge.log(TAG + "showCapsule failed: " + t.getMessage());
        }
    }
}
