package org.pytgcalls.ntgcallsx;

import org.drinkless.tdlib.TdApi;
import io.github.pytgcalls.FramesCallback;
import io.github.pytgcalls.RemoteSourceChangeCallback;
import io.github.pytgcalls.StreamEndCallback;
import org.thunderdog.challegram.telegram.Tdlib;
import org.thunderdog.challegram.voip.NetworkStats;
import org.thunderdog.challegram.voip.annotation.CallNetworkType;

public interface CallInterface {
  boolean isVideoSupported();

  void setFrameCallback(FramesCallback callback);

  void setRemoteSourceChangeCallback(RemoteSourceChangeCallback callback);

  void setStreamEndCallback(StreamEndCallback callback);

  void clearFrameCallback();

  void clearVideoCallbacks();

  boolean isReconnecting();

  long getCallDuration();

  void setAudioOutputGainControlEnabled(boolean enabled);

  void handleIncomingSignalingData(byte[] data);

  void setEchoCancellationStrength(int strength);

  void setMicDisabled(boolean disabled);

  boolean setCameraEnabled(boolean enabled, boolean front);

  boolean setScreenShareEnabled(boolean enabled);

  long getConnectionId();

  void setNetworkType(@CallNetworkType int type);

  void getNetworkStats(NetworkStats stats);

  void performDestroy();

  CharSequence collectDebugLog();

  TdApi.Call getCall();

  Tdlib tdlib();

  boolean isInitiated();

  String getLibraryName();

  String getLibraryVersion();
}
