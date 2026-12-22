package com.zhh.webapp;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.webkit.WebView;

public class BackgroundWebView extends WebView {
    public BackgroundWebView(Context context) { super(context); }
    public BackgroundWebView(Context context, AttributeSet attrs) { super(context, attrs); }
    public BackgroundWebView(Context context, AttributeSet attrs, int defStyleAttr) { super(context, attrs, defStyleAttr); }

    @Override
    protected void onWindowVisibilityChanged(int visibility) {
        if (AppConfig.BACKGROUND_SERVICE && visibility != View.VISIBLE) {
            super.onWindowVisibilityChanged(View.VISIBLE);
        } else {
            super.onWindowVisibilityChanged(visibility);
        }
    }
}
