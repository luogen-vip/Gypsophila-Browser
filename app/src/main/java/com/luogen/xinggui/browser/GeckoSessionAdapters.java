package com.luogen.xinggui.browser;

import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.WebRequestError;
import org.mozilla.geckoview.WebResponse;

import java.util.List;

public final class GeckoSessionAdapters {
    private GeckoSessionAdapters() {}

    public interface Callbacks {
        void onLocation(String url);
        void onCanGoBack(boolean value);
        void onCanGoForward(boolean value);
        void onLoadError(int code);
        void onPageStart(String url);
        void onProgress(int percent);
        void onPageStop(boolean success);
        void onTitle(String title);
        void onExternalResponse(WebResponse response);
        void onCrash();
        void onAlert(String message);
    }

    public static void install(GeckoSession session, final Callbacks cb) {
        session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public void onLocationChange(GeckoSession s, String url,
                                         List<GeckoSession.PermissionDelegate.ContentPermission> permissions,
                                         Boolean hasUserGesture) {
                if (url != null) cb.onLocation(url);
            }

            @Override
            public void onCanGoBack(GeckoSession s, boolean value) { cb.onCanGoBack(value); }

            @Override
            public void onCanGoForward(GeckoSession s, boolean value) { cb.onCanGoForward(value); }

            @Override
            public GeckoResult<String> onLoadError(GeckoSession s, String uri, WebRequestError error) {
                cb.onLoadError(error == null ? 0 : error.code);
                return null;
            }
        });

        session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onPageStart(GeckoSession s, String url) { cb.onPageStart(url == null ? "" : url); }

            @Override
            public void onPageStop(GeckoSession s, boolean success) { cb.onPageStop(success); }

            @Override
            public void onProgressChange(GeckoSession s, int percent) { cb.onProgress(percent); }
        });

        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onTitleChange(GeckoSession s, String title) {
                if (title != null && !title.isEmpty()) cb.onTitle(title);
            }

            @Override
            public void onExternalResponse(GeckoSession s, WebResponse response) { cb.onExternalResponse(response); }

            @Override
            public void onCrash(GeckoSession s) { cb.onCrash(); }
        });

        session.setPromptDelegate(new GeckoSession.PromptDelegate() {
            @Override
            public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession s, AlertPrompt prompt) {
                cb.onAlert(prompt.message == null ? "网页提示" : prompt.message);
                return GeckoResult.fromValue(prompt.dismiss());
            }

            @Override
            public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession s, ButtonPrompt prompt) {
                cb.onAlert(prompt.message == null ? "网页确认" : prompt.message);
                return GeckoResult.fromValue(prompt.confirm(0));
            }

            @Override
            public GeckoResult<PromptResponse> onTextPrompt(GeckoSession s, TextPrompt prompt) {
                cb.onAlert(prompt.message == null ? "网页输入" : prompt.message);
                return GeckoResult.fromValue(prompt.confirm(prompt.defaultValue == null ? "" : prompt.defaultValue));
            }
        });
    }
}
