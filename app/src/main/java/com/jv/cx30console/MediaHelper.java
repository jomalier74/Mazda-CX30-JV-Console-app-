package com.jv.cx30console;

import android.content.ActivityNotFoundException;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.net.Uri;

import java.util.List;

/**
 * Shows and controls whatever is playing (YouTube, YouTube Music, Spotify, podcast apps...)
 * and opens those apps. Needs the same notification access the turn arrows use.
 */
public class MediaHelper {

    public interface Listener {
        void onMedia();
    }

    public static final String[] YOUTUBE = {"com.google.android.youtube"};
    public static final String[] YT_MUSIC = {"com.google.android.apps.youtube.music"};
    public static final String[] SPOTIFY = {"com.spotify.music"};
    public static final String[] RADIO = {"com.clearchannel.iheartradio.controller", "tunein.player", "com.audacy.android", "com.radio.fmradio"};
    public static final String[] PODCASTS = {"au.com.shiftyjelly.pocketcasts", "com.bambuna.podcastaddict", "com.spotify.music", "com.google.android.apps.youtube.music"};

    private final Context ctx;
    private final Listener listener;
    private MediaSessionManager msm;
    private MediaController controller;
    private MediaSessionManager.OnActiveSessionsChangedListener sessionsListener;

    private final MediaController.Callback cb = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            listener.onMedia();
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            listener.onMedia();
        }

        @Override
        public void onSessionDestroyed() {
            refresh();
        }
    };

    public MediaHelper(Context ctx, Listener listener) {
        this.ctx = ctx;
        this.listener = listener;
    }

    private ComponentName listenerComponent() {
        return new ComponentName(ctx, NavListenerService.class);
    }

    public void start() {
        try {
            msm = (MediaSessionManager) ctx.getSystemService(Context.MEDIA_SESSION_SERVICE);
            sessionsListener = controllers -> pick(controllers);
            msm.addOnActiveSessionsChangedListener(sessionsListener, listenerComponent());
            refresh();
        } catch (SecurityException e) {
            msm = null; // notification access not granted yet
        } catch (Exception ignored) {
        }
    }

    public void stop() {
        try {
            if (msm != null && sessionsListener != null) msm.removeOnActiveSessionsChangedListener(sessionsListener);
        } catch (Exception ignored) {
        }
        if (controller != null) {
            try {
                controller.unregisterCallback(cb);
            } catch (Exception ignored) {
            }
        }
        controller = null;
    }

    public void refresh() {
        if (msm == null) return;
        try {
            pick(msm.getActiveSessions(listenerComponent()));
        } catch (Exception ignored) {
        }
    }

    private boolean picking;

    private void pick(List<MediaController> list) {
        if (picking) return;
        picking = true;
        try {
            pickInner(list);
        } finally {
            picking = false;
        }
    }

    private void pickInner(List<MediaController> list) {
        MediaController best = null;
        if (list != null) {
            for (MediaController m : list) {
                PlaybackState s = m.getPlaybackState();
                if (s != null && s.getState() == PlaybackState.STATE_PLAYING) {
                    best = m;
                    break;
                }
                if (best == null) best = m;
            }
        }
        if (controller != null) {
            try {
                controller.unregisterCallback(cb);
            } catch (Exception ignored) {
            }
        }
        controller = best;
        if (controller != null) {
            try {
                controller.registerCallback(cb);
            } catch (Exception ignored) {
            }
        }
        listener.onMedia();
    }

    public boolean hasSession() {
        return controller != null;
    }

    public boolean isPlaying() {
        PlaybackState s = controller == null ? null : controller.getPlaybackState();
        return s != null && s.getState() == PlaybackState.STATE_PLAYING;
    }

    public String title() {
        MediaMetadata m = controller == null ? null : controller.getMetadata();
        if (m == null) return "";
        CharSequence t = m.getText(MediaMetadata.METADATA_KEY_TITLE);
        return t == null ? "" : t.toString();
    }

    public String artist() {
        MediaMetadata m = controller == null ? null : controller.getMetadata();
        if (m == null) return "";
        CharSequence t = m.getText(MediaMetadata.METADATA_KEY_ARTIST);
        if (t == null) t = m.getText(MediaMetadata.METADATA_KEY_ALBUM);
        return t == null ? "" : t.toString();
    }

    public String appName() {
        if (controller == null) return "";
        try {
            PackageManager pm = ctx.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(controller.getPackageName(), 0);
            return pm.getApplicationLabel(ai).toString();
        } catch (Exception e) {
            return controller.getPackageName();
        }
    }

    /** 0..1 progress, or -1 if unknown. */
    public float progress() {
        if (controller == null) return -1;
        MediaMetadata m = controller.getMetadata();
        PlaybackState s = controller.getPlaybackState();
        if (m == null || s == null) return -1;
        long dur = m.getLong(MediaMetadata.METADATA_KEY_DURATION);
        if (dur <= 0) return -1;
        return Math.max(0f, Math.min(1f, s.getPosition() / (float) dur));
    }

    public void playPause() {
        if (controller == null) return;
        if (isPlaying()) controller.getTransportControls().pause();
        else controller.getTransportControls().play();
    }

    public void next() {
        if (controller != null) controller.getTransportControls().skipToNext();
    }

    public void previous() {
        if (controller != null) controller.getTransportControls().skipToPrevious();
    }

    /** Jumps forward or back; falls back to next/previous if the app can't seek. */
    public void jump(int seconds) {
        if (controller == null) return;
        PlaybackState s = controller.getPlaybackState();
        if (s != null && (s.getActions() & PlaybackState.ACTION_SEEK_TO) != 0) {
            long pos = Math.max(0, s.getPosition() + seconds * 1000L);
            controller.getTransportControls().seekTo(pos);
        } else if (seconds > 0) {
            controller.getTransportControls().fastForward();
        } else {
            controller.getTransportControls().rewind();
        }
    }

    /** Opens the first installed app from the list, else its Play Store page. Returns a short message. */
    public String open(String[] packages, String storeSearch) {
        PackageManager pm = ctx.getPackageManager();
        for (String pkg : packages) {
            Intent i = pm.getLaunchIntentForPackage(pkg);
            if (i != null) {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                ctx.startActivity(i);
                return null;
            }
        }
        Intent store = new Intent(Intent.ACTION_VIEW, Uri.parse(packages.length == 1
                ? "market://details?id=" + packages[0]
                : "market://search?q=" + Uri.encode(storeSearch)));
        store.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            ctx.startActivity(store);
        } catch (ActivityNotFoundException e) {
            Intent web = new Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=" + Uri.encode(storeSearch)));
            web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                ctx.startActivity(web);
            } catch (Exception ignored) {
            }
        }
        return "Not installed: opening the Play Store";
    }
}
