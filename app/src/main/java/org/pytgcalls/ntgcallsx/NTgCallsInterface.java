package org.pytgcalls.ntgcallsx;
import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.Point;
import android.text.TextUtils;
import android.view.Display;
import android.view.WindowManager;

import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import org.drinkless.tdlib.TdApi;
import io.github.pytgcalls.ConnectionChangeCallback;
import io.github.pytgcalls.ConnectionInfo;
import io.github.pytgcalls.ConnectionKind;
import io.github.pytgcalls.ConnectionState;
import io.github.pytgcalls.FramesCallback;
import io.github.pytgcalls.NTgCalls;
import io.github.pytgcalls.RemoteSourceChangeCallback;
import io.github.pytgcalls.SignalingDataCallback;
import io.github.pytgcalls.StreamEndCallback;
import io.github.pytgcalls.devices.JavaVideoCapturerModule;
import io.github.pytgcalls.exceptions.ConnectionException;
import io.github.pytgcalls.exceptions.ConnectionNotFoundException;
import io.github.pytgcalls.media.AudioDescription;
import io.github.pytgcalls.media.DeviceInfo;
import io.github.pytgcalls.media.Format;
import io.github.pytgcalls.media.MediaDescription;
import io.github.pytgcalls.media.MediaDevices;
import io.github.pytgcalls.media.MediaSource;
import io.github.pytgcalls.media.StreamMode;
import io.github.pytgcalls.media.VideoDescription;
import io.github.pytgcalls.p2p.RTCServer;

import io.github.pytgcalls.BuildConfig;
import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.unsorted.AppContext;
import org.thunderdog.challegram.unsorted.Settings;
import org.thunderdog.challegram.voip.ConnectionStateListener;
import org.thunderdog.challegram.voip.NetworkStats;
import org.thunderdog.challegram.voip.VoIPInstance;
import org.thunderdog.challegram.voip.annotation.CallState;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.FileNotFoundException;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

public class NTgCallsInterface implements CallInterface {
  private static final long CALL_ID = 0;
  private final NTgCalls ntgcalls;
  private final @Nullable AudioDescription micDescription;
  private static final int AUTO_DETECT = -1;
  private final Tdlib tdlib;
  private final TdApi.Call call;
  private final List<DeviceInfo> cachedCameras;
  private final List<DeviceInfo> cachedScreens;
  private final Object captureLock = new Object();
  private @Nullable VideoDescription activeCamera;
  private @Nullable VideoDescription activeScreen;
  private volatile boolean destroying;
  private volatile boolean everConnected;
  private volatile boolean reconnecting;

  private static final FramesCallback NO_OP_FRAMES = (callId, mode, device, frames) -> { };
  private static final RemoteSourceChangeCallback NO_OP_REMOTE_SOURCE = (callId, source) -> { };
  private static final StreamEndCallback NO_OP_STREAM_END = (callId, type, device) -> { };
  private static final SignalingDataCallback NO_OP_SIGNALING = (callId, data) -> { };
  private static final ConnectionChangeCallback NO_OP_CONNECTION = (callId, state) -> { };

  public NTgCallsInterface (
    Tdlib tdlib,
    TdApi.Call call,
    TdApi.CallStateReady state,
    ConnectionStateListener listener,
    boolean forceTcp,
    boolean initialCameraEnabled,
    boolean initialCameraFront
  ) throws ConnectionException, FileNotFoundException {
    this.tdlib = tdlib;
    this.call = call;
    if (ContextCompat.checkSelfPermission(
      AppContext.get(),
      Manifest.permission.RECORD_AUDIO
    ) != PackageManager.PERMISSION_GRANTED) {
      throw new SecurityException("No microphone permission");
    }
    MediaDevices devices = NTgCalls.getMediaDevices();
    if (devices.microphone.isEmpty() || devices.speaker.isEmpty()) {
      throw new IllegalStateException("No audio devices available");
    }
    cachedCameras = devices.camera;
    cachedScreens = devices.screen;
    ntgcalls = new NTgCalls();
    ntgcalls.onSignalingData((callId, data) -> {
      if (!destroying) {
        listener.onSignallingDataEmitted(data);
      }
    });
    ntgcalls.onConnectionChange((chatId, callNetworkState) -> {
      if (callNetworkState.kind != ConnectionKind.NORMAL) {
        return; // presentation connection state must not finish the main call
      }
      if (destroying) {
        return; // local hangup already in progress
      }
      if (callNetworkState.state == ConnectionState.CONNECTED) {
        everConnected = true;
        reconnecting = false;
        listener.onConnectionStateChanged(null, CallState.ESTABLISHED);
      } else if (callNetworkState.state == ConnectionState.CONNECTING) {
        if (everConnected) {
          reconnecting = true;
          listener.onConnectionStateChanged(null, CallState.RECONNECTING);
        }
      } else if (callNetworkState.state == ConnectionState.FAILED ||
        callNetworkState.state == ConnectionState.TIMEOUT ||
        callNetworkState.state == ConnectionState.CLOSED) {
        reconnecting = false;
        // CLOSED also arrives for a remote disconnect, after which NTgCalls removes the call.
        listener.onConnectionStateChanged(null, CallState.FAILED);
      }
    });
    micDescription = new AudioDescription(
      MediaSource.DEVICE,
      48000,
      1,
      devices.microphone.get(0).metadata,
      true
    );
    if (initialCameraEnabled) {
      activeCamera = createCameraDescription(initialCameraFront);
    }
    ntgcalls.createP2pCall(CALL_ID);
    try {
      if (activeCamera != null) {
        try {
          ntgcalls.setStreamSources(
            CALL_ID,
            StreamMode.CAPTURE,
            new MediaDescription(
              micDescription,
              null,
              activeCamera,
              null
            )
          );
        } catch (Throwable cameraError) {
          Log.w(Log.TAG_VOIP, "Failed to start initial camera, falling back to audio", cameraError);
          activeCamera = null;
          ntgcalls.setStreamSources(
            CALL_ID,
            StreamMode.CAPTURE,
            new MediaDescription(
              micDescription,
              null,
              null,
              null
            )
          );
        }
      } else {
        ntgcalls.setStreamSources(
          CALL_ID,
          StreamMode.CAPTURE,
          new MediaDescription(
            micDescription,
            null,
            null,
            null
          )
        );
      }
      VideoDescription remoteVideoDescription = new VideoDescription(
        MediaSource.EXTERNAL,
        AUTO_DETECT,
        AUTO_DETECT,
        30,
        "",
        true,
        Format.I420
      );
      ntgcalls.setStreamSources(
        CALL_ID,
        StreamMode.PLAYBACK,
        new MediaDescription(
          new AudioDescription(
            MediaSource.DEVICE,
            48000,
            2,
            devices.speaker.get(0).metadata,
            true
          ),
          null,
          remoteVideoDescription,
          remoteVideoDescription
        )
      );
      ntgcalls.skipExchange(CALL_ID, state.encryptionKey, call.isOutgoing);
      var rtcServers = Arrays.stream(state.servers)
        .map(server -> {
          if (server.type instanceof TdApi.CallServerTypeWebrtc webrtc) {
            return new RTCServer(
              server.id,
              server.ipAddress,
              server.ipv6Address,
              server.port,
              webrtc.username,
              webrtc.password,
              webrtc.supportsTurn,
              webrtc.supportsStun,
              forceTcp,
              null
            );
          } else {
            var reflector = (TdApi.CallServerTypeTelegramReflector) server.type;
            return new RTCServer(
              server.id,
              server.ipAddress,
              server.ipv6Address,
              server.port,
              null,
              null,
              true,
              false,
              forceTcp || reflector.isTcp,
              reflector.peerTag
            );
          }
        }).collect(Collectors.toList());
      ntgcalls.connectP2p(
        CALL_ID,
        rtcServers,
        List.of(state.protocol.libraryVersions),
        state.allowP2p,
        TextUtils.isEmpty(state.customParameters) ? null : state.customParameters
      );
    } catch (Throwable t) {
      destroying = true;
      ntgcalls.onSignalingData(NO_OP_SIGNALING);
      ntgcalls.onConnectionChange(NO_OP_CONNECTION);
      try {
        ntgcalls.stop(CALL_ID);
      } catch (Throwable ignored) { }
      throw t;
    }
  }

  @Override
  public boolean isVideoSupported () {
    return true;
  }

  @Override
  public void setFrameCallback (FramesCallback callback) {
    ntgcalls.onFrames(callback != null ? callback : NO_OP_FRAMES);
  }

  @Override
  public void setRemoteSourceChangeCallback (RemoteSourceChangeCallback callback) {
    ntgcalls.onRemoteSourceChange(callback != null ? callback : NO_OP_REMOTE_SOURCE);
  }

  @Override
  public void setStreamEndCallback (StreamEndCallback callback) {
    ntgcalls.onStreamEnd(callback != null ? callback : NO_OP_STREAM_END);
  }

  @Override
  public boolean isReconnecting () {
    return reconnecting;
  }

  @Override
  public long getCallDuration () {
    if (!everConnected) {
      return VoIPInstance.DURATION_UNKNOWN;
    }
    try {
      return ntgcalls.time(CALL_ID, StreamMode.PLAYBACK) * 1000;
    } catch (ConnectionNotFoundException e) {
      return VoIPInstance.DURATION_UNKNOWN;
    }
  }

  @Override
  public void setAudioOutputGainControlEnabled (boolean enabled) {
    // NTgCalls has no public API for output gain control; WebRTC handles it internally.
  }

  @Override
  public void handleIncomingSignalingData (byte[] data) {
    try {
      ntgcalls.sendSignalingData(CALL_ID, data);
    } catch (ConnectionException e) {
      Log.e(Log.TAG_VOIP, "Error sending signaling data", e);
    }
  }

  @Override
  public void setEchoCancellationStrength (int strength) {
    // NTgCalls has no public API for the echo cancellation strength.
  }

  @Override
  public void setMicDisabled (boolean disabled) {
    try {
      if (disabled) {
        ntgcalls.mute(CALL_ID);
      } else {
        ntgcalls.unmute(CALL_ID);
      }
    } catch (ConnectionNotFoundException e) {
      Log.e(Log.TAG_VOIP, "Error setting call settings", e);
    }
  }

  private void applyCaptureSourcesLocked () throws ConnectionNotFoundException {
    ntgcalls.setStreamSources(
      CALL_ID,
      StreamMode.CAPTURE,
      new MediaDescription(
        micDescription,
        null,
        activeCamera,
        activeScreen
      )
    );
  }

  private @Nullable VideoDescription createCameraDescription (boolean front) {
    if (ContextCompat.checkSelfPermission(
      AppContext.get(),
      Manifest.permission.CAMERA
    ) != PackageManager.PERMISSION_GRANTED) {
      Log.w(Log.TAG_VOIP, "No camera permission, ignoring camera request");
      return null;
    }
    List<DeviceInfo> cameras = cachedCameras.isEmpty()
      ? NTgCalls.getMediaDevices().camera
      : cachedCameras;
    String cameraId = findCameraId(cameras, front);
    if (cameraId == null) {
      Log.w(Log.TAG_VOIP, "No camera available for the call");
      return null;
    }
    Settings settings = Settings.instance();
    return new VideoDescription(
      MediaSource.DEVICE,
      settings.ntgCallsVideoWidth(),
      settings.ntgCallsVideoHeight(),
      30,
      cameraId,
      true
    );
  }

  public boolean hasActiveCamera () {
    synchronized (captureLock) {
      return activeCamera != null;
    }
  }

  @Override
  public boolean setCameraEnabled (boolean enabled, boolean front) {
    synchronized (captureLock) {
      try {
        if (enabled) {
          VideoDescription camera = createCameraDescription(front);
          if (camera == null) {
            return false;
          }
          activeCamera = camera;
        } else {
          activeCamera = null;
        }
        applyCaptureSourcesLocked();
        return true;
      } catch (Throwable e) {
        Log.e(Log.TAG_VOIP, "Error setting camera", e);
        if (enabled) {
          activeCamera = null;
        }
        return false;
      }
    }
  }

  @Override
  public boolean setScreenShareEnabled (boolean enabled) {
    synchronized (captureLock) {
      try {
        if (enabled) {
          var size = getScreenCaptureSize();
          List<DeviceInfo> screens = cachedScreens.isEmpty()
            ? NTgCalls.getMediaDevices().screen
            : cachedScreens;
          if (screens.isEmpty()) {
            Log.w(Log.TAG_VOIP, "No screen capture source available");
            return false;
          }
          activeScreen = new VideoDescription(
            MediaSource.DESKTOP,
            size.x,
            size.y,
            30,
            screens.get(0).metadata,
            true
          );
        } else {
          activeScreen = null;
        }
        applyCaptureSourcesLocked();
        if (!enabled) {
          JavaVideoCapturerModule.setMediaProjectionPermissionResult(null);
        }
        return enabled;
      } catch (Throwable e) {
        Log.e(Log.TAG_VOIP, "Error setting screen share", e);
        activeScreen = null;
        JavaVideoCapturerModule.setMediaProjectionPermissionResult(null);
        return false;
      }
    }
  }

  @Override
  public long getConnectionId () {
    return 0;
  }

  @Override
  public void setNetworkType (int type) {
    // NTgCalls manages network candidates internally.
  }

  @Override
  public void getNetworkStats (NetworkStats stats) {
    // NTgCalls doesn't expose per-interface byte counters.
  }

  @Override
  public void clearFrameCallback () {
    setFrameCallback(NO_OP_FRAMES);
  }

  @Override
  public void clearVideoCallbacks () {
    setFrameCallback(NO_OP_FRAMES);
    setRemoteSourceChangeCallback(NO_OP_REMOTE_SOURCE);
    setStreamEndCallback(NO_OP_STREAM_END);
  }

  @Override
  public void performDestroy () {
    destroying = true;
    reconnecting = false;
    clearVideoCallbacks();
    ntgcalls.onSignalingData(NO_OP_SIGNALING);
    ntgcalls.onConnectionChange(NO_OP_CONNECTION);
    synchronized (captureLock) {
      activeCamera = null;
      activeScreen = null;
    }
    JavaVideoCapturerModule.setMediaProjectionPermissionResult(null);
    try {
      ntgcalls.stop(CALL_ID);
    } catch (ConnectionNotFoundException e) {
      Log.e(Log.TAG_VOIP, "Error stopping call", e);
    }
  }

  @Override
  public CharSequence collectDebugLog () {
    return "NTgCalls " + BuildConfig.VERSION_NAME + ", cpu usage: " + (int) (ntgcalls.cpuUsage() * 100) + "%";
  }

  @Override
  public TdApi.Call getCall () {
    return call;
  }

  @Override
  public Tdlib tdlib () {
    return tdlib;
  }

  @Override
  public boolean isInitiated () {
    return ntgcalls.calls().containsKey(CALL_ID);
  }

  @Override
  public String getLibraryName () {
    return "ntgcalls";
  }

  @Override
  public String getLibraryVersion () {
    return BuildConfig.VERSION_NAME;
  }

  private static @Nullable String findCameraId (List<DeviceInfo> cameras, boolean front) {
    if (cameras.isEmpty()) {
      return null;
    }
    String fallback = cameras.get(0).metadata;
    for (DeviceInfo camera : cameras) {
      try {
        if (new JSONObject(camera.metadata).optBoolean("is_front", !front) == front) {
          return camera.metadata;
        }
      } catch (JSONException ignored) { }
    }
    return fallback;
  }

  private static Point getScreenCaptureSize() {
    WindowManager wm = (WindowManager) AppContext.get().getSystemService(Context.WINDOW_SERVICE);
    Display display = wm.getDefaultDisplay();
    Point size = new Point();
    display.getRealSize(size);
    float aspect;
    if (size.x > size.y) {
      aspect = size.y / (float) size.x;
    } else {
      aspect = size.x / (float) size.y;
    }
    int dx = -1;
    int dy = -1;
    for (int a = 1; a <= 100; a++) {
      float val = a * aspect;
      if (val == (int) val) {
        if (size.x > size.y) {
          dx = a;
          dy = (int) (a * aspect);
        } else {
          dy = a;
          dx = (int) (a * aspect);
        }
        break;
      }
    }
    if (dx != -1 && aspect != 1) {
      while (size.x > 1000 || size.y > 1000 || size.x % 4 != 0 || size.y % 4 != 0) {
        size.x -= dx;
        size.y -= dy;
        if (size.x < 800 && size.y < 800) {
          dx = -1;
          break;
        }
      }
    }
    if (dx == -1 || aspect == 1) {
      float scale = Math.max(size.x / 970.0f, size.y / 970.0f);
      size.x = (int) Math.ceil((size.x / scale) / 4.0f) * 4;
      size.y = (int) Math.ceil((size.y / scale) / 4.0f) * 4;
    }
    return size;
  }
}
