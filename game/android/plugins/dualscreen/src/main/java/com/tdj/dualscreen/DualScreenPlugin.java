package com.tdj.dualscreen;

import android.app.Activity;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.util.Log;
import android.view.Display;

import org.godotengine.godot.Godot;
import org.godotengine.godot.plugin.GodotPlugin;
import org.godotengine.godot.plugin.UsedByGodot;

/**
 * 副屏插件 (Godot Android plugin v2, 单例名 SwordmanDualScreen)。
 * 双屏机 (AYN Thor) 上主屏跑游戏, 副屏用 Android 的 Presentation 单独显示战场 HUD, 与游戏同进程、同一份数据。
 * GDScript 侧: Engine.get_singleton("SwordmanDualScreen").showHud() 返回副屏编号 (没有副屏返回 -1)。
 */
public class DualScreenPlugin extends GodotPlugin {
    private static final String TAG = "SwordmanHUD";
    public static final String NAME = "SwordmanDualScreen";

    private HudPresentation hud;

    public DualScreenPlugin(Godot godot) {
        super(godot);
    }

    @Override
    public String getPluginName() {
        return NAME;
    }

    /** 在副屏上打开 HUD; 返回副屏的 display id, 没有副屏 (或还没拿到 Activity) 返回 -1 */
    @UsedByGodot
    public int showHud() {
        final Activity act = getActivity();
        if (act == null) {
            Log.w(TAG, "showHud: activity 还没就绪");
            return -1;
        }
        final Display display = findSecondaryDisplay(act);
        if (display == null) {
            Log.w(TAG, "showHud: 没有找到副屏");
            return -1;
        }
        act.runOnUiThread(() -> {
            try {
                if (hud != null) {
                    hud.dismiss();
                    hud = null;
                }
                hud = new HudPresentation(act, display);
                hud.show();
                Log.i(TAG, "副屏 HUD 已显示: display " + display.getDisplayId());
            } catch (Exception e) {
                Log.e(TAG, "副屏 HUD 打开失败", e);
            }
        });
        return display.getDisplayId();
    }

    /** 关掉副屏 HUD */
    @UsedByGodot
    public void hideHud() {
        final Activity act = getActivity();
        if (act == null) {
            return;
        }
        act.runOnUiThread(() -> {
            if (hud != null) {
                hud.dismiss();
                hud = null;
            }
        });
    }

    /** 副屏 HUD 是否正在显示 */
    @UsedByGodot
    public boolean isHudShown() {
        return hud != null && hud.isShowing();
    }

    /** GDScript 推来的战场数据 (JSON): 幕名 / 回合 / 敌我友人数 / 单位表 / 情报; 副屏不在时不收 */
    @UsedByGodot
    public void setData(String json) {
        final HudPresentation h = hud;
        if (h == null || json == null) {
            return;
        }
        h.setData(json);
    }

    /** 本关原版地图缩略图 (PNG 字节), 换关时推一次 */
    @UsedByGodot
    public void setMapImage(byte[] png) {
        final HudPresentation h = hud;
        if (h == null || png == null || png.length == 0) {
            return;
        }
        h.setMapImage(png);
    }

    /** 副屏 = 第一个不是默认画面的显示器 (双屏机的第二块屏带 FLAG_PRESENTATION) */
    private static Display findSecondaryDisplay(Context c) {
        DisplayManager dm = (DisplayManager) c.getSystemService(Context.DISPLAY_SERVICE);
        if (dm == null) {
            return null;
        }
        for (Display d : dm.getDisplays()) {
            if (d.getDisplayId() == Display.DEFAULT_DISPLAY) {
                continue;
            }
            if (d.getState() != Display.STATE_ON) {
                continue;
            }
            return d;
        }
        return null;
    }

    @Override
    public void onMainDestroy() {
        hideHud();
        super.onMainDestroy();
    }
}
