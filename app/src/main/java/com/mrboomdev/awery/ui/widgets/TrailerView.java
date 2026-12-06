package com.mrboomdev.awery.ui.widgets;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.view.View;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import androidx.annotation.NonNull;

/**
 * A looping YouTube trailer without any controls, used as the background of the details hero.
 * It is the official YouTube IFrame player inside a WebView. The page reports back when the video really
 * plays, or when it can't be embedded, so the caller can keep showing a still image until then.
 */
@SuppressLint("SetJavaScriptEnabled")
public class TrailerView extends WebView {
	private Listener listener;

	public interface Listener {
		void onPlaying();
		void onFailed();
	}

	public TrailerView(@NonNull Context context) {
		super(context);
		setBackgroundColor(Color.BLACK);
		setVerticalScrollBarEnabled(false);
		setHorizontalScrollBarEnabled(false);
		setOverScrollMode(OVER_SCROLL_NEVER);
		setClickable(false);
		setFocusable(false);

		// It is only a picture, a touch must never reach YouTube's own UI
		setOnTouchListener((v, event) -> true);

		var settings = getSettings();
		settings.setJavaScriptEnabled(true);
		settings.setDomStorageEnabled(true);
		settings.setCacheMode(WebSettings.LOAD_DEFAULT);
		settings.setMediaPlaybackRequiresUserGesture(false);
		// The phone version of the embed draws buttons over the video, the desktop one doesn't with controls=0
		settings.setUserAgentString("Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36");
		setLayerType(LAYER_TYPE_HARDWARE, null);

		setWebViewClient(new WebViewClient() {
			@Override
			public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
				return request.isForMainFrame();
			}
		});

		addJavascriptInterface(new Object() {
			@JavascriptInterface
			public void onState(int state) {
				if(state == 1) post(() -> {
					if(listener != null) listener.onPlaying();
				});
			}

			@JavascriptInterface
			public void onError(int code) {
				post(() -> {
					if(listener != null) listener.onFailed();
				});
			}
		}, "Android");
	}

	public void play(@NonNull String videoId, boolean muted, Listener listener) {
		this.listener = listener;

		var html = "<html><head><meta name='viewport' content='width=device-width,initial-scale=1'/>"
				+ "<style>html,body{margin:0;height:100%;background:#000;overflow:hidden}"
				// A 16:9 video that fills a tall hero: full height, centered, the sides are cropped
				+ "#p{position:absolute;top:0;left:50%;height:100vh;width:177.78vh;transform:translateX(-50%);pointer-events:none}</style></head>"
				+ "<body><div id='p'></div><script src='https://www.youtube.com/iframe_api'></script><script>"
				+ "var player;function onYouTubeIframeAPIReady(){player=new YT.Player('p',{width:'100%',height:'100%',videoId:'" + videoId + "',"
				+ "playerVars:{autoplay:1,controls:0,mute:" + (muted ? 1 : 0) + ",loop:1,playlist:'" + videoId + "',modestbranding:1,rel:0,playsinline:1,disablekb:1,fs:0,iv_load_policy:3},"
				+ "events:{onReady:function(e){" + (muted ? "e.target.mute();" : "") + "e.target.playVideo();},"
				+ "onStateChange:function(e){Android.onState(e.data);},onError:function(e){Android.onError(e.data);}}});}"
				+ "</script></body></html>";

		loadDataWithBaseURL("https://www.youtube.com", html, "text/html", "utf-8", null);
	}

	public void setMuted(boolean muted) {
		evaluateJavascript("if(window.player){player." + (muted ? "mute" : "unMute") + "();}", null);
	}

	public void pausePlayback() {
		evaluateJavascript("if(window.player){player.pauseVideo();}", null);
		onPause();
	}

	public void resumePlayback() {
		onResume();
		evaluateJavascript("if(window.player){player.playVideo();}", null);
	}

	public void release() {
		listener = null;
		stopLoading();
		loadUrl("about:blank");
		removeAllViews();
		destroy();
	}

	@Override
	public void setVisibility(int visibility) {
		super.setVisibility(visibility);
	}
}
