package com.tdj.dualscreen;

import android.app.Presentation;
import android.content.Context;
import android.os.Bundle;
import android.view.Display;
import android.view.View;
import android.view.WindowManager;

/** 副屏窗口: 一块全屏、常亮的 Presentation, 内容就是 HudView */
public class HudPresentation extends Presentation {

    private HudView view;
    private String pendingData;   // HudView 建好之前先到的数据, onCreate 时补上
    private byte[] pendingPng;

    public HudPresentation(Context outer, Display display) {
        super(outer, display);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        view = new HudView(getContext());
        setContentView(view);
        if (pendingPng != null) {
            view.setMapImage(pendingPng);
        }
        if (pendingData != null) {
            view.setData(pendingData);
        }
        hideSystemBars();
    }

    /** 战场数据 (JSON) */
    public void setData(String json) {
        pendingData = json;
        HudView v = view;
        if (v != null) {
            v.setData(json);
        }
    }

    /** 本关地图缩略图 (PNG) */
    public void setMapImage(byte[] png) {
        pendingPng = png;
        HudView v = view;
        if (v != null) {
            v.setMapImage(png);
        }
    }

    private void hideSystemBars() {
        View v = getWindow().getDecorView();
        v.setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }
}
