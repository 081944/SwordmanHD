package com.tdj.dualscreen;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.View;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;

/**
 * 副屏战斗 HUD: 1240x1080 的暗底 + 金线卡片布局 (设计稿 side_panel_design.png)。
 * 数据由 GDScript 侧 (scripts/dual_screen.gd) 从战场场景的 side_panel_data() 定时推过来 (JSON);
 * 地图缩略图是原版「地圖」素材渲染成的 PNG, 换关时推一次。
 * 战场以外 (标题 / 城镇 / 剧情) 显示待机页。
 */
public class HudView extends View {
    private static final float DW = 1240f, DH = 1080f;

    private static final int GOLD = 0xFFC9A96A;
    private static final int GOLD_HI = 0xFFE7C27A;
    private static final int TEXT = 0xFFF2EDE4;
    private static final int MUTED = 0xFF8B8578;
    private static final int DIM = 0xFF686358;
    private static final int CARD = 0xFF111318;
    private static final int LINE = 0xFF282520;
    private static final int P = 0xFF8FB8F0;   // 我方
    private static final int A = 0xFF86CFA0;   // 友军
    private static final int E = 0xFFE2857A;   // 敌方
    private static final int MP = 0xFF9C8FE0;  // 术力
    private static final int BAR_BG = 0xFF22252C;
    private static final int[] CAMP_COLOR = {P, A, E};
    private static final String[] CAMP_NAME = {"我方", "友軍", "敵軍"};

    private static final int LEFT = 0, CENTER = 1, RIGHT = 2, CENTER_MID = 3;

    // 状态位 (engine/rules/unit_state.gd 的 ST_*)
    private static final int[] ST_BITS = {0x1, 0x2, 0x4, 0x8, 0x10, 0x20, 0x40, 0x80, 0x200, 0x400, 0x800, 0x1000, 0x2000};
    private static final String[] ST_NAMES = {"攻昇", "防昇", "技昇", "速昇", "技禦", "術禦", "狂暴", "麻痺",
            "地縛", "封咒", "幻影", "中毒", "冰結"};

    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final Paint imagePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final RectF box = new RectF();
    private final Rect srcRect = new Rect();

    private final Typeface tfSans = Typeface.create("sans-serif", Typeface.NORMAL);
    private final Typeface tfSansB = Typeface.create("sans-serif", Typeface.BOLD);
    private final Typeface tfSerif = Typeface.create("serif", Typeface.NORMAL);

    /** 战场数据 (GDScript 线程写, UI 线程读: 整个对象换掉, 不就地改) */
    private volatile Hud hud;
    private volatile Bitmap map;

    public HudView(Context c) {
        super(c);
        setBackgroundColor(0xFF07080A);
    }

    /** 收到一帧战场数据 (JSON); 解析失败保留上一帧 */
    public void setData(String json) {
        try {
            hud = Hud.parse(json);
        } catch (Exception e) {
            return;
        }
        postInvalidateOnAnimation();
    }

    /** 收到本关地图缩略图 (原版素材渲染的 PNG) */
    public void setMapImage(byte[] png) {
        Bitmap b = null;
        try {
            b = BitmapFactory.decodeByteArray(png, 0, png.length);
        } catch (Exception ignored) {
        }
        if (b == null) {
            return;
        }
        map = b;
        postInvalidateOnAnimation();
    }

    @Override
    protected void onDraw(Canvas c) {
        float k = Math.min(getWidth() / DW, getHeight() / DH);
        float ox = (getWidth() - DW * k) / 2f, oy = (getHeight() - DH * k) / 2f;
        c.save();
        c.translate(ox, oy);
        c.scale(k, k);
        Hud h = hud;
        if (h == null) {
            waiting(c);
        } else if (!"battle".equals(h.mode)) {
            idle(c, h);
        } else {
            battle(c, h, map);
        }
        c.restore();
    }

    // ---------------------------------------------------------------- 战场页

    private void battle(Canvas c, Hud h, Bitmap bmp) {
        topBar(c, h);
        leftOrder(c, h);
        centerMap(c, h, bmp);
        briefing(c, h);
        rightUnit(c, h);
        bottomOverview(c, h);
        text(c, "副屏 · 與遊戲即時同步", 48, 1044, 11, 0xFF58534D, LEFT, false, false);
        text(c, String.format("第 %d 關 · %d × %d 格", h.stage + 1, h.gw, h.gh), 1192, 1044, 11, 0xFF58534D, RIGHT, false, false);
    }

    private void topBar(Canvas c, Hud h) {
        text(c, String.format("STAGE %02d", h.stage + 1), 48, 34, 13, GOLD, LEFT, false, false);
        String title = h.title.isEmpty() ? "戰場" : h.title;
        float ts = fitSize(title, 640f, 44f);
        text(c, title, 48, 54, ts, TEXT, LEFT, true, false);
        float pillX = Math.min(48 + measure(title, ts) + 20f, 700f);
        pill(c, pillX, 66, pillX + 64, 96, 15, 0xFF1E1A12, 0xFF504228);
        text(c, "戰鬥", pillX + 32, 81, 14, GOLD_HI, CENTER_MID, false, false);

        String phase = h.phaseName();
        int phaseColor = h.phaseCamp() == 2 ? E : (h.phaseCamp() == 1 ? A : P);
        pill(c, 742, 64, 846, 96, 16, 0xFF14161C, 0xFF282C34);
        text(c, phase, 794, 80, 14, phaseColor, CENTER_MID, false, false);
        pill(c, 856, 64, 960, 96, 16, 0xFF14161C, 0xFF282C34);
        text(c, "回合 " + h.turn, 908, 80, 14, MUTED, CENTER_MID, false, false);
        pill(c, 970, 64, 1192, 96, 16, 0xFF14161C, 0xFF282C34);
        text(c, "敵 " + h.enemy + " · 我 " + h.player + " · 友 " + h.ally, 1081, 80, 14, MUTED, CENTER_MID, false, false);
        hair(c, 48, 124, 1192, 124, 0xFF322C22);
    }

    // ---------------------------------------------------------------- 左: 行动顺序

    private void leftOrder(Canvas c, Hud h) {
        card(c, 40, 150, 240, 810, 16);
        corner(c, 40, 166, 1, 1);
        text(c, "行動順序", 60, 170, 13, MUTED, LEFT, false, false);
        text(c, "MAN", 224, 171, 11, DIM, RIGHT, false, false);
        hair(c, 60, 196, 220, 196, LINE);

        ArrayList<Unit> alive = h.alive();
        float y = 208;
        int shown = 0;
        for (Unit u : alive) {
            if (shown >= 8) {
                break;
            }
            boolean now = u.uid == h.actor;
            int col = CAMP_COLOR[u.camp()];
            if (now) {
                pill(c, 52, y, 228, y + 52, 10, 0xFF211D14, 0xFF54462A);
                fill.setColor(GOLD_HI);
                c.drawRect(52, y, 55, y + 52, fill);
            }
            text(c, String.valueOf(shown + 1), 68, y + (now ? 26 : 20), 13, now ? GOLD_HI : DIM, CENTER_MID, false, false);
            float boxY = now ? y + 11 : y + 5;
            tile(c, 84, boxY, 30, 8, campTileFill(u.camp()), campTileStroke(u.camp()));
            text(c, firstChar(u.name), 99, boxY + 15, 14, col, CENTER_MID, false, false);
            text(c, clip(u.name, 90f, 15f), 122, boxY + 4, 15, now ? TEXT : 0xFFB7B2A6, LEFT, false, false);
            bar(c, 122, boxY + 24, 92, 4, u.hp / (float) Math.max(1, u.hpMax), col);
            if (u.acted) {
                text(c, "已", 216, boxY + 4, 10, DIM, RIGHT, false, false);
            }
            y += now ? 54 : 44;
            shown++;
        }
        if (alive.size() > shown) {
            text(c, String.format("+%d 人", alive.size() - shown), 60, y, 11, DIM, LEFT, false, false);
        }

        hair(c, 60, 576, 220, 576, LINE);
        text(c, "當前單位", 60, 590, 11, DIM, LEFT, false, false);
        Unit actor = h.actorUnit();
        if (actor != null) {
            text(c, clip(actor.name, 156f, 18f), 60, 608, 18, TEXT, LEFT, true, false);
            pill(c, 60, 640, 220, 716, 12, 0xFF17191F, 0xFF282520);
            text(c, "回合", 76, 654, 11, DIM, LEFT, false, false);
            text(c, String.valueOf(h.turn), 76, 674, 28, TEXT, LEFT, true, false);
            text(c, "待操作 " + h.ready + " 人", 204, 656, 11, MUTED, RIGHT, false, false);
            text(c, "殘存敵軍 " + h.enemy + " · 友軍 " + h.ally, 76, 694, 11, MUTED, LEFT, false, false);
        } else {
            text(c, "尚未選定", 60, 608, 18, MUTED, LEFT, false, false);
            pill(c, 60, 640, 220, 716, 12, 0xFF17191F, 0xFF282520);
            text(c, "回合", 76, 654, 11, DIM, LEFT, false, false);
            text(c, String.valueOf(h.turn), 76, 674, 28, TEXT, LEFT, true, false);
            text(c, "待操作 " + h.ready + " 人", 204, 656, 11, MUTED, RIGHT, false, false);
            text(c, "殘存敵軍 " + h.enemy + " · 友軍 " + h.ally, 76, 694, 11, MUTED, LEFT, false, false);
        }
    }

    // ---------------------------------------------------------------- 中: 原版地图缩略图

    private static final float MAPX = 256, MAPY = 150, MAPW = 728, MAPH = 384;

    private void centerMap(Canvas c, Hud h, Bitmap bmp) {
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(0xFF0C1310);
        c.drawRect(MAPX, MAPY, MAPX + MAPW, MAPY + MAPH, fill);

        RectF dst = new RectF(MAPX, MAPY, MAPX + MAPW, MAPY + MAPH);
        if (bmp != null && bmp.getWidth() > 0 && bmp.getHeight() > 0) {
            float s = Math.min(MAPW / bmp.getWidth(), MAPH / bmp.getHeight());
            float w = bmp.getWidth() * s, hgt = bmp.getHeight() * s;
            dst = new RectF(MAPX + (MAPW - w) / 2f, MAPY + (MAPH - hgt) / 2f, MAPX + (MAPW + w) / 2f, MAPY + (MAPH + hgt) / 2f);
            srcRect.set(0, 0, bmp.getWidth(), bmp.getHeight());
            c.drawBitmap(bmp, srcRect, dst, imagePaint);
        } else {
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(1f);
            line.setColor(0xFF111A16);
            for (int gy = 0; gy < MAPH; gy += 46) {
                c.drawLine(MAPX, MAPY + gy, MAPX + MAPW, MAPY + gy, line);
            }
            for (int gx = 0; gx < MAPW; gx += 46) {
                c.drawLine(MAPX + gx, MAPY, MAPX + gx, MAPY + MAPH, line);
            }
        }

        // 单位点: 格坐标 -> 缩略图像素 (缩略图每格固定像素, 按图宽 / 格数换算)
        if (h.gw > 0 && h.gh > 0) {
            float cw = dst.width() / h.gw, ch = dst.height() / h.gh;
            for (int[] d : h.dots) {
                float x0 = dst.left + d[0] * cw, y0 = dst.top + d[1] * ch;
                int camp = Math.min(Math.max(d[2], 0), 2);
                fill.setStyle(Paint.Style.FILL);
                fill.setColor(CAMP_COLOR[camp]);
                c.drawRect(x0, y0, x0 + 7, y0 + 7, fill);
                line.setStyle(Paint.Style.STROKE);
                line.setStrokeWidth(1f);
                line.setColor(0xFF080A08);
                c.drawRect(x0, y0, x0 + 7, y0 + 7, line);
            }
            Unit actor = h.actorUnit();
            if (actor != null) {
                float x0 = dst.left + actor.x * cw, y0 = dst.top + actor.y * ch;
                line.setColor(GOLD_HI);
                line.setStrokeWidth(2f);
                c.drawRect(x0 - 4, y0 - 4, x0 + 11, y0 + 11, line);
            }
        }

        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1f);
        line.setColor(0xFF443824);
        box.set(MAPX, MAPY, MAPX + MAPW, MAPY + MAPH);
        c.drawRoundRect(box, 18, 18, line);
        corner(c, MAPX + 18, MAPY + 18, 1, 1);
        corner(c, MAPX + MAPW - 18, MAPY + MAPH - 18, -1, -1);

        pill(c, 272, 162, 356, 186, 8, 0xFF0A0F0C, 0xFF28322A);
        text(c, "全局地圖", 284, 167, 12, 0xFF96A496, LEFT, false, false);

        String[] legend = {"我方", "友軍", "敵軍"};
        int[] legendColor = {P, A, E};
        float[] legendX = {288, 348, 408};
        for (int i = 0; i < 3; i++) {
            fill.setStyle(Paint.Style.FILL);
            fill.setColor(legendColor[i]);
            c.drawRect(legendX[i], MAPY + MAPH - 30, legendX[i] + 8, MAPY + MAPH - 22, fill);
            line.setColor(0xFF080A08);
            c.drawRect(legendX[i], MAPY + MAPH - 30, legendX[i] + 8, MAPY + MAPH - 22, line);
            text(c, legend[i], legendX[i] + 14, MAPY + MAPH - 31, 11, 0xFF96A396, LEFT, false, false);
        }
    }

    // ---------------------------------------------------------------- 中下: 战场情报 (胜利 / 失败条件)

    private void briefing(Canvas c, Hud h) {
        card(c, 256, 550, 984, 810, 14);
        text(c, "戰場情報", 276, 564, 11, MUTED, LEFT, false, false);
        hair(c, 276, 582, 964, 582, LINE);
        text(c, "勝利條件", 276, 594, 11, DIM, LEFT, false, false);
        wrap(c, h.win, 276, 614, 686, 15, 0xFFD9D3C6, 2, 20);
        text(c, "失敗條件", 276, 664, 11, DIM, LEFT, false, false);
        wrap(c, h.lose, 276, 684, 686, 15, 0xFFD9D3C6, 2, 20);
        text(c, "在場 " + h.alive().size() + " 個單位 · 待操作 " + h.ready, 964, 790, 11, DIM, RIGHT, false, false);
    }

    // ---------------------------------------------------------------- 右: 当前行动单位

    private void rightUnit(Canvas c, Hud h) {
        card(c, 1000, 150, 1200, 810, 16);
        corner(c, 1000, 166, 1, 1);
        text(c, "當前單位", 1018, 170, 13, MUTED, LEFT, false, false);
        hair(c, 1018, 196, 1184, 196, LINE);

        Unit u = h.actorUnit();
        if (u == null) {
            text(c, "尚未選定", 1018, 206, 19, TEXT, LEFT, true, false);
            text(c, "選擇我方單位行動", 1018, 234, 12, MUTED, LEFT, false, false);
            hair(c, 1018, 268, 1184, 268, LINE);
            text(c, "我方待操作", 1018, 286, 11, DIM, LEFT, false, false);
            text(c, h.ready + " 人", 1184, 284, 16, P, RIGHT, false, false);
            hair(c, 1018, 320, 1184, 320, LINE);
            text(c, "戰況", 1018, 336, 12, MUTED, LEFT, false, false);
            text(c, "敵軍殘存", 1018, 360, 11, DIM, LEFT, false, false);
            text(c, String.valueOf(h.enemy), 1184, 358, 14, E, RIGHT, false, false);
            text(c, "我軍存活", 1018, 382, 11, DIM, LEFT, false, false);
            text(c, String.valueOf(h.player), 1184, 380, 14, P, RIGHT, false, false);
            text(c, "友軍存活", 1018, 404, 11, DIM, LEFT, false, false);
            text(c, String.valueOf(h.ally), 1184, 402, 14, A, RIGHT, false, false);
            return;
        }

        int camp = u.camp();
        int col = CAMP_COLOR[camp];
        tile(c, 1016, 208, 54, 12, campTileFill(camp), campTileStroke(camp));
        text(c, firstChar(u.name), 1043, 235, 22, col, CENTER_MID, true, false);
        text(c, clip(u.name, 104f, 20f), 1082, 212, 20, TEXT, LEFT, true, false);
        text(c, CAMP_NAME[camp] + " · Lv " + u.lv, 1082, 240, 12, MUTED, LEFT, false, false);

        text(c, "體", 1018, 282, 11, MUTED, LEFT, false, false);
        bar(c, 1040, 288, 100, 6, u.hp / (float) Math.max(1, u.hpMax), col);
        text(c, u.hp + "/" + u.hpMax, 1184, 280, 12, 0xFFCFC9BC, RIGHT, false, false);
        text(c, "術", 1018, 308, 11, MUTED, LEFT, false, false);
        bar(c, 1040, 314, 100, 6, u.mp / (float) Math.max(1, u.mpMax), MP);
        text(c, u.mp + "/" + u.mpMax, 1184, 306, 12, 0xFFCFC9BC, RIGHT, false, false);

        hair(c, 1018, 340, 1184, 340, LINE);
        text(c, "座標", 1018, 356, 11, DIM, LEFT, false, false);
        text(c, u.x + ", " + u.y, 1184, 354, 13, 0xFFCFC9BC, RIGHT, false, false);
        text(c, "行動", 1018, 380, 11, DIM, LEFT, false, false);
        text(c, u.acted ? "已行動" : "未行動", 1184, 378, 13, u.acted ? DIM : GOLD_HI, RIGHT, false, false);
        text(c, "待操作", 1018, 404, 11, DIM, LEFT, false, false);
        text(c, h.ready + " 人", 1184, 402, 13, 0xFFCFC9BC, RIGHT, false, false);

        hair(c, 1018, 428, 1184, 428, LINE);
        text(c, "狀態", 1018, 442, 11, MUTED, LEFT, false, false);
        int[] bits = h.statusBits(u);
        if (bits.length == 0) {
            text(c, "正常", 1018, 464, 12, 0xFF969084, LEFT, false, false);
        } else {
            float cx = 1016;
            float cy = 456;
            int shown = 0;
            for (int b : bits) {
                if (shown >= 8) {
                    text(c, "+" + (bits.length - shown), 1018, cy + 15, 11, DIM, LEFT, false, false);
                    break;
                }
                String nm = statusName(b);
                float w = measure(nm, 11) + 16;
                if (cx + w > 1184) {
                    cx = 1016;
                    cy += 26;
                }
                boolean bad = b == 0x80 || b == 0x200 || b == 0x400 || b == 0x1000 || b == 0x2000;
                pill(c, cx, cy, cx + w, cy + 22, 8, bad ? 0xFF281818 : 0xFF1E1C2C, 0);
                text(c, nm, cx + w / 2f, cy + 11, 11, bad ? 0xFFF0AFA6 : 0xFFBFB0FF, CENTER_MID, false, false);
                cx += w + 8;
                shown++;
            }
        }

        hair(c, 1018, 560, 1184, 560, 0xFF383022);
        text(c, "戰況", 1018, 574, 12, MUTED, LEFT, false, false);
        text(c, "敵軍殘存", 1018, 598, 11, DIM, LEFT, false, false);
        text(c, String.valueOf(h.enemy), 1184, 596, 14, E, RIGHT, false, false);
        text(c, "我軍存活", 1018, 620, 11, DIM, LEFT, false, false);
        text(c, String.valueOf(h.player), 1184, 618, 14, P, RIGHT, false, false);
        text(c, "友軍存活", 1018, 642, 11, DIM, LEFT, false, false);
        text(c, String.valueOf(h.ally), 1184, 640, 14, A, RIGHT, false, false);
        text(c, "回合", 1018, 664, 11, DIM, LEFT, false, false);
        text(c, String.valueOf(h.turn), 1184, 662, 14, 0xFFCFC9BC, RIGHT, false, false);
    }

    // ---------------------------------------------------------------- 下: 敌我总览

    private static final int ROW_MAX = 5;

    private void bottomOverview(Canvas c, Hud h) {
        card(c, 40, 826, 1200, 1024, 16);
        text(c, "敵我總覽", 64, 840, 12, MUTED, LEFT, false, false);
        int mine = h.player + h.ally;
        text(c, "我軍 · 友軍 " + mine, 64, 860, 10, DIM, LEFT, false, false);
        text(c, "敵軍 · 殘存 " + h.enemy, 652, 860, 10, DIM, LEFT, false, false);
        hair(c, 64, 872, 1176, 872, LINE);

        ArrayList<Unit> mineUnits = new ArrayList<>();
        ArrayList<Unit> foes = new ArrayList<>();
        for (Unit u : h.alive()) {
            if (u.camp() == 2) {
                foes.add(u);
            } else {
                mineUnits.add(u);
            }
        }
        for (int i = 0; i < ROW_MAX; i++) {
            float yy = 886 + i * 28;
            if (i < mineUnits.size()) {
                Unit u = mineUnits.get(i);
                int col = CAMP_COLOR[u.camp()];
                text(c, clip(u.name, 66f, 13f), 64, yy, 13, col == A ? 0xFFA6D3B2 : 0xFFC9C3B6, LEFT, false, false);
                bar(c, 136, yy + 6, 372, 6, u.hp / (float) Math.max(1, u.hpMax), col);
                text(c, u.hp + "/" + u.hpMax, 556, yy, 11, DIM, RIGHT, false, false);
            }
            if (i < foes.size()) {
                Unit u = foes.get(i);
                text(c, clip(u.name, 66f, 13f), 652, yy, 13, 0xFFD8BDB8, LEFT, false, false);
                bar(c, 722, yy + 6, 372, 6, u.hp / (float) Math.max(1, u.hpMax), E);
                text(c, u.hp + "/" + u.hpMax, 1144, yy, 11, DIM, RIGHT, false, false);
            }
        }
        if (mineUnits.size() > ROW_MAX) {
            text(c, "+" + (mineUnits.size() - ROW_MAX) + " 人", 556, 886 + ROW_MAX * 28 - 4, 10, DIM, RIGHT, false, false);
        }
        if (foes.size() > ROW_MAX) {
            text(c, "+" + (foes.size() - ROW_MAX) + " 人", 1144, 886 + ROW_MAX * 28 - 4, 10, DIM, RIGHT, false, false);
        }
        hair(c, 620, 878, 620, 1016, LINE);
    }

    // ---------------------------------------------------------------- 待机 / 等待数据

    private void idle(Canvas c, Hud h) {
        card(c, 300, 380, 940, 640, 20);
        corner(c, 300, 396, 1, 1);
        corner(c, 940, 624, -1, -1);
        text(c, "待  機", 620, 440, 40, TEXT, CENTER, true, false);
        text(c, h.scene.isEmpty() ? "副屏" : h.scene, 620, 500, 18, GOLD, CENTER, false, false);
        text(c, "進入戰場後同步顯示戰場情報", 620, 546, 13, MUTED, CENTER, false, false);
        text(c, "副屏 HUD · 1240 × 1080", 620, 600, 11, DIM, CENTER, false, false);
    }

    private void waiting(Canvas c) {
        text(c, "等待戰場資料…", 620, 520, 22, MUTED, CENTER, false, false);
    }

    // ---------------------------------------------------------------- 画图小件

    private void text(Canvas c, String s, float x, float y, float size, int color, int align, boolean serif, boolean bold) {
        Paint p = textPaint;
        p.setTextSize(size);
        p.setColor(color);
        p.setTypeface(serif ? tfSerif : (bold ? tfSansB : tfSans));
        p.setStyle(Paint.Style.FILL);
        float w = p.measureText(s);
        float tx = x;
        if (align == CENTER || align == CENTER_MID) {
            tx = x - w / 2f;
        } else if (align == RIGHT) {
            tx = x - w;
        }
        Paint.FontMetrics fm = p.getFontMetrics();
        float baseline = align == CENTER_MID ? y - (fm.ascent + fm.descent) / 2f : y - fm.ascent;
        c.drawText(s, tx, baseline, p);
    }

    /** 折行画多行 (最多 maxLines 行), 返回画了几行 */
    private int wrap(Canvas c, String s, float x, float y, float maxW, float size, int color, int maxLines, float lineH) {
        if (s == null || s.isEmpty()) {
            text(c, "—", x, y, size, DIM, LEFT, false, false);
            return 1;
        }
        textPaint.setTextSize(size);
        textPaint.setTypeface(tfSans);
        StringBuilder cur = new StringBuilder();
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            String cand = cur.toString() + ch;
            if (cur.length() > 0 && textPaint.measureText(cand) > maxW) {
                text(c, cur.toString(), x, y + n * lineH, size, color, LEFT, false, false);
                n++;
                cur.setLength(0);
                if (n >= maxLines) {
                    return n;
                }
            }
            cur.append(ch);
        }
        if (cur.length() > 0 && n < maxLines) {
            text(c, cur.toString(), x, y + n * lineH, size, color, LEFT, false, false);
            n++;
        }
        return n;
    }

    private float measure(String s, float size) {
        textPaint.setTextSize(size);
        textPaint.setTypeface(tfSans);
        return textPaint.measureText(s);
    }

    private float fitSize(String s, float maxW, float size) {
        float ts = size;
        while (ts > 12f && measure(s, ts) > maxW) {
            ts -= 2f;
        }
        return ts;
    }

    /** 超宽截断加省略号 */
    private String clip(String s, float maxW, float size) {
        if (s == null) {
            return "";
        }
        if (measure(s, size) <= maxW) {
            return s;
        }
        String out = s;
        while (out.length() > 1 && measure(out + "…", size) > maxW) {
            out = out.substring(0, out.length() - 1);
        }
        return out + "…";
    }

    private static String firstChar(String s) {
        return s == null || s.isEmpty() ? "?" : s.substring(0, 1);
    }

    private static String statusName(int bit) {
        for (int i = 0; i < ST_BITS.length; i++) {
            if (ST_BITS[i] == bit) {
                return ST_NAMES[i];
            }
        }
        return String.format("0x%X", bit);
    }

    private static int campTileFill(int camp) {
        return camp == 1 ? 0xFF16231B : (camp == 2 ? 0xFF2C191A : 0xFF16202E);
    }

    private static int campTileStroke(int camp) {
        return camp == 1 ? 0xFF365842 : (camp == 2 ? 0xFF5C3233 : 0xFF384A64);
    }

    private void hair(Canvas c, float x0, float y0, float x1, float y1, int color) {
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1f);
        line.setColor(color);
        c.drawLine(x0, y0, x1, y1, line);
    }

    private void card(Canvas c, float l, float t, float r, float b, float rad) {
        box.set(l, t, r, b);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(CARD);
        c.drawRoundRect(box, rad, rad, fill);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1f);
        line.setColor(0xFF2A2620);
        c.drawRoundRect(box, rad, rad, line);
    }

    private void pill(Canvas c, float l, float t, float r, float b, float rad, int fillColor, int strokeColor) {
        box.set(l, t, r, b);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(fillColor);
        c.drawRoundRect(box, rad, rad, fill);
        if ((strokeColor >>> 24) != 0) {
            line.setStyle(Paint.Style.STROKE);
            line.setStrokeWidth(1f);
            line.setColor(strokeColor);
            c.drawRoundRect(box, rad, rad, line);
        }
    }

    private void bar(Canvas c, float x, float y, float w, float h, float ratio, int color) {
        float r = h / 2f;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(BAR_BG);
        box.set(x, y, x + w, y + h);
        c.drawRoundRect(box, r, r, fill);
        if (ratio > 0f) {
            box.set(x, y, x + Math.max(w * Math.min(ratio, 1f), h), y + h);
            fill.setColor(color);
            c.drawRoundRect(box, r, r, fill);
        }
    }

    private void corner(Canvas c, float x, float y, float sx, float sy) {
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1f);
        line.setColor(GOLD);
        c.drawLine(x, y, x + sx * 18, y, line);
        c.drawLine(x, y, x, y + sy * 18, line);
    }

    /** 圆角方块 (行动顺序 / 当前单位的头像格): 底 + 边框 */
    private void tile(Canvas c, float x, float y, float size, float rad, int fillColor, int strokeColor) {
        box.set(x, y, x + size, y + size);
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(fillColor);
        c.drawRoundRect(box, rad, rad, fill);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeWidth(1f);
        line.setColor(strokeColor);
        c.drawRoundRect(box, rad, rad, line);
    }

    // ---------------------------------------------------------------- 数据

    /** 一个在场单位 */
    private static final class Unit {
        int uid, side, hp, hpMax, mp, mpMax, lv, status, x, y;
        String name = "";
        boolean npcAlly, alive = true, shown = true, acted;

        int camp() {
            return side == 1 ? 2 : (npcAlly ? 1 : 0);
        }
    }

    /** 一帧战场数据 (GDScript 侧 side_panel_data 的 JSON) */
    private static final class Hud {
        String mode = "idle", scene = "", title = "", win = "", lose = "";
        int stage, turn, ready, actor = -1, gw, gh;
        int enemy, player, ally;
        final ArrayList<Unit> units = new ArrayList<>();
        final ArrayList<int[]> dots = new ArrayList<>();

        static Hud parse(String json) throws Exception {
            JSONObject o = new JSONObject(json);
            Hud h = new Hud();
            h.mode = o.optString("mode", "idle");
            h.scene = o.optString("scene", "");
            h.title = o.optString("title", "");
            h.stage = o.optInt("stage", 0);
            h.turn = o.optInt("turn", 0);
            h.ready = o.optInt("ready", 0);
            h.actor = o.optInt("actor", -1);
            h.gw = o.optInt("w", 0);
            h.gh = o.optInt("h", 0);
            JSONObject brief = o.optJSONObject("briefing");
            if (brief != null) {
                h.win = brief.optString("win", "");
                h.lose = brief.optString("lose", "");
                if (h.title.isEmpty()) {
                    h.title = brief.optString("title", "");
                }
            }
            JSONArray counts = o.optJSONArray("counts");
            if (counts != null) {
                h.enemy = counts.optInt(0, 0);
                h.player = counts.optInt(1, 0);
                h.ally = counts.optInt(2, 0);
                if (h.turn == 0) {
                    h.turn = counts.optInt(3, 0);
                }
            }
            JSONArray arr = o.optJSONArray("units");
            if (arr != null) {
                for (int i = 0; i < arr.length(); i++) {
                    JSONObject u = arr.optJSONObject(i);
                    if (u == null) {
                        continue;
                    }
                    Unit nu = new Unit();
                    nu.uid = u.optInt("uid", i);
                    nu.name = u.optString("name", "");
                    nu.side = u.optInt("side", 0);
                    nu.npcAlly = u.optBoolean("npc_ally", false);
                    nu.hp = u.optInt("hp", 0);
                    nu.hpMax = u.optInt("hp_max", 1);
                    nu.mp = u.optInt("mp", 0);
                    nu.mpMax = u.optInt("mp_max", 0);
                    nu.alive = u.optBoolean("alive", true);
                    nu.shown = u.optBoolean("shown", true);
                    nu.acted = u.optBoolean("acted", false);
                    nu.lv = u.optInt("lv", 1);
                    nu.status = u.optInt("status", 0);
                    nu.x = u.optInt("x", 0);
                    nu.y = u.optInt("y", 0);
                    h.units.add(nu);
                }
            }
            JSONArray dots = o.optJSONArray("dots");
            if (dots != null) {
                for (int i = 0; i < dots.length(); i++) {
                    JSONArray d = dots.optJSONArray(i);
                    if (d == null || d.length() < 3) {
                        continue;
                    }
                    h.dots.add(new int[]{d.optInt(0, 0), d.optInt(1, 0), d.optInt(2, 0)});
                }
            }
            return h;
        }

        ArrayList<Unit> alive() {
            ArrayList<Unit> out = new ArrayList<>();
            for (Unit u : units) {
                if (u.alive && u.shown) {
                    out.add(u);
                }
            }
            return out;
        }

        Unit actorUnit() {
            Unit found = null;
            for (Unit u : units) {
                if (u.uid == actor && u.alive) {
                    found = u;
                    break;
                }
            }
            return found;
        }

        int phaseCamp() {
            Unit u = actorUnit();
            return u == null ? 0 : u.camp();
        }

        String phaseName() {
            int c = phaseCamp();
            if (c == 2) {
                return "敵方行動";
            }
            if (c == 1) {
                return "友軍行動";
            }
            return ready > 0 ? "我方行動" : "我方待命";
        }

        int[] statusBits(Unit u) {
            int n = 0;
            for (int b : ST_BITS) {
                if ((u.status & b) != 0) {
                    n++;
                }
            }
            int[] out = new int[n];
            int i = 0;
            for (int b : ST_BITS) {
                if ((u.status & b) != 0) {
                    out[i++] = b;
                }
            }
            return out;
        }
    }
}
