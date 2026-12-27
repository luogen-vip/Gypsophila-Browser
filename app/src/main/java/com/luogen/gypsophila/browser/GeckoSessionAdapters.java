package com.luogen.gypsophila.browser;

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
        void onFullScreen(boolean enabled);
        void onContextMenu(String linkUri, String linkText);
        void onAndroidPermissionsRequest(String[] permissions,
                                         GeckoSession.PermissionDelegate.Callback callback);
        void onMediaPermissionRequest(String uri,
                                      GeckoSession.PermissionDelegate.MediaSource[] videoSources,
                                      GeckoSession.PermissionDelegate.MediaSource[] audioSources,
                                      GeckoSession.PermissionDelegate.MediaCallback callback);
        GeckoResult<Integer> onContentPermissionRequest(
                GeckoSession.PermissionDelegate.ContentPermission permission);
        GeckoResult<GeckoSession> onNewSession(String uri);
        GeckoResult<GeckoSession.PromptDelegate.PromptResponse> onFilePrompt(
                GeckoSession.PromptDelegate.FilePrompt prompt);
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

            @Override
            public GeckoResult<GeckoSession> onNewSession(GeckoSession s, String uri) {
                return cb.onNewSession(uri);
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

        session.setPermissionDelegate(new GeckoSession.PermissionDelegate() {
            @Override
            public void onAndroidPermissionsRequest(GeckoSession s, String[] permissions,
                                                    Callback callback) {
                cb.onAndroidPermissionsRequest(permissions == null ? new String[0] : permissions, callback);
            }

            @Override
            public GeckoResult<Integer> onContentPermissionRequest(GeckoSession s,
                                                                  ContentPermission permission) {
                return cb.onContentPermissionRequest(permission);
            }

            @Override
            public void onMediaPermissionRequest(GeckoSession s, String uri,
                                                 MediaSource[] videoSources,
                                                 MediaSource[] audioSources,
                                                 MediaCallback callback) {
                cb.onMediaPermissionRequest(uri == null ? "" : uri, videoSources, audioSources, callback);
            }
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

            @Override
            public void onFullScreen(GeckoSession s, boolean enabled) { cb.onFullScreen(enabled); }

            @Override
            public void onContextMenu(GeckoSession s, int left, int top, ContextElement element) {
                if (element == null) return;
                cb.onContextMenu(element.linkUri, element.linkText);
            }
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

            @Override
            public GeckoResult<PromptResponse> onFilePrompt(GeckoSession s, FilePrompt prompt) {
                return cb.onFilePrompt(prompt);
            }
        });
    }
}
