package io.github.ysl_ovo.douyuplus;

import android.app.Application;
import android.content.Context;
import android.util.Log;
import io.github.ysl_ovo.douyuplus.hooks.AdBlockHook;
import io.github.ysl_ovo.douyuplus.hooks.AddOneHook;
import io.github.ysl_ovo.douyuplus.hooks.AiStrengthenHook;
import io.github.ysl_ovo.douyuplus.hooks.AutoQualityHook;
import io.github.ysl_ovo.douyuplus.hooks.DanmuCleanHook;
import io.github.ysl_ovo.douyuplus.hooks.DanmuMergeHook;
import io.github.ysl_ovo.douyuplus.hooks.DanmuSuffixHook;
import io.github.ysl_ovo.douyuplus.hooks.DisableUpdateHook;
import io.github.ysl_ovo.douyuplus.hooks.HomeTabHook;
import io.github.ysl_ovo.douyuplus.hooks.PadModeHook;
import io.github.ysl_ovo.douyuplus.hooks.PerformanceHook;
import io.github.ysl_ovo.douyuplus.hooks.SettingsHook;
import io.github.ysl_ovo.douyuplus.hooks.XingzhiHook;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedHelpers;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public class HookEntry implements IXposedHookLoadPackage {
    private static final String TAG = "DouyuPlus";
    public static final String TARGET_PACKAGE = "air.tv.douyu.android";
    private static volatile boolean sHooksInitialized = false;

    @Override
    public void handleLoadPackage(final XC_LoadPackage.LoadPackageParam lpparam) throws Throwable {
        if (!TARGET_PACKAGE.equals(lpparam.packageName)) {
            return;
        }

        Log.i(TAG, "Loading DouyuPlus for package: " + lpparam.packageName + ", process: " + lpparam.processName);

        // 在 Application.attach(Context) 时读取 SharedPreferences 配置并挂载对应 Hook
        try {
            XposedHelpers.findAndHookMethod(Application.class, "attach", Context.class, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) throws Throwable {
                    Context ctx = (Context) param.args[0];
                    DouyuPlusConfig.init(ctx);
                    initHooks(lpparam);
                }
            });
        } catch (Throwable t) {
            Log.w(TAG, "Failed to hook Application.attach, initializing hooks directly", t);
            initHooks(lpparam);
        }
    }

    private static synchronized void initHooks(XC_LoadPackage.LoadPackageParam lpparam) {
        if (sHooksInitialized) {
            return;
        }
        sHooksInitialized = true;

        // 后台省电与统计风控净化（跨主进程与推送子进程生效）
        if (DouyuPlusConfig.isPerformanceEnabled()) {
            PerformanceHook.hook(lpparam);
        }

        // 非主进程仅挂载后台服务拦截，跳过主界面与播放器 UI Hook
        if (lpparam.processName != null && !TARGET_PACKAGE.equals(lpparam.processName)) {
            Log.i(TAG, "Skipping UI/Player hooks in sub-process: " + lpparam.processName);
            return;
        }

        // 0. 设置页「斗鱼Plus 增强与平板设置」入口（始终挂载）
        SettingsHook.hook(lpparam);

        // 1. 首屏/启动关键 Hook 保持同步挂载
        if (DouyuPlusConfig.isPadModeEnabled()) PadModeHook.hook(lpparam);
        if (DouyuPlusConfig.isAdBlockEnabled()) AdBlockHook.hook(lpparam);
        HomeTabHook.hook(lpparam);
        DisableUpdateHook.hook(lpparam);

        // 2. 直播间/弹幕/画质类 Hook 移至后台线程异步挂载，降低冷启动阻塞
        Thread lazyHookThread = new Thread(() -> {
            try {
                if (DouyuPlusConfig.isAddOneNoCdEnabled()) AddOneHook.hook(lpparam);
                if (DouyuPlusConfig.isDanmuSuffixEnabled()) DanmuSuffixHook.hook(lpparam);
                if (DouyuPlusConfig.isDanmuCleanEnabled()) DanmuCleanHook.hook(lpparam);
                if (DouyuPlusConfig.isDanmuMergeEnabled()) DanmuMergeHook.hook(lpparam);
                if (DouyuPlusConfig.isAiStrengthenEnabled()) AiStrengthenHook.hook(lpparam);
                AutoQualityHook.hook(lpparam);
                if (DouyuPlusConfig.isXingzhiEnabled()) XingzhiHook.hook(lpparam);
                if (DouyuPlusConfig.isDebugModeEnabled()) TestRunner.init(lpparam);
                Log.i(TAG, "Lazy room/player hooks initialized");
            } catch (Throwable t) {
                Log.e(TAG, "Lazy hook initialization failed", t);
            }
        }, "DouyuPlus-LazyHooks");
        lazyHookThread.setDaemon(true);
        lazyHookThread.start();
    }
}
