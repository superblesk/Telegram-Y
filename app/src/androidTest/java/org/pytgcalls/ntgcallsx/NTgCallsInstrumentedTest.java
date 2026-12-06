/*
 * This file is a part of Telegram Y
 * Copyright © 2026 (theblesk286@gmail.com)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * File created on 04/12/2026
 */
package org.pytgcalls.ntgcallsx;

import static com.google.common.truth.Truth.assertThat;

import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Assume;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import io.github.pytgcalls.NTgCalls;
import io.github.pytgcalls.media.DeviceInfo;
import io.github.pytgcalls.media.MediaDevices;
import io.github.pytgcalls.p2p.Protocol;

@RunWith(AndroidJUnit4.class)
public class NTgCallsInstrumentedTest {
  @Test
  public void nativeLibraryLoadsAndReturnsValidProtocol () {
    Protocol protocol = NTgCalls.getProtocol();
    assertThat(protocol).isNotNull();
    assertThat(protocol.min_layer).isGreaterThan(0);
    assertThat(protocol.max_layer).isAtLeast(protocol.min_layer);
    assertThat(protocol.library_versions).isNotEmpty();
  }

  @Test
  public void mediaDevicesDiscovery_succeeds () {
    Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    Assume.assumeFalse(
      "Skipping on API 22 emulator where NTgCalls JavaVideoCapturerModule throws NPE",
      Build.VERSION.SDK_INT <= Build.VERSION_CODES.LOLLIPOP_MR1 &&
        Build.FINGERPRINT.contains("generic")
    );
    Assume.assumeTrue(
      "Device has no camera hardware; skipping NTgCalls.getMediaDevices()",
      context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA) ||
      context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_FRONT)
    );
    MediaDevices devices = NTgCalls.getMediaDevices();
    assertThat(devices).isNotNull();
    assertThat(devices.microphone).isNotNull();
    assertThat(devices.speaker).isNotNull();
    assertThat(devices.camera).isNotNull();
    assertThat(devices.screen).isNotNull();
  }

  @Test
  public void ntgCallsInstance_initialStateIsIdle () {
    NTgCalls ntgcalls = new NTgCalls();
    assertThat(ntgcalls.calls()).isEmpty();
    assertThat(Double.isNaN(ntgcalls.cpuUsage())).isFalse();
  }

  @Test
  public void findCameraId_selectsMatchingFacingAndFallsBack () {
    assertThat(NTgCallsInterface.findCameraId(Collections.emptyList(), true)).isNull();

    DeviceInfo back = new DeviceInfo("Back", "{\"id\":\"0\",\"is_front\":false}");
    DeviceInfo front = new DeviceInfo("Front", "{\"id\":\"1\",\"is_front\":true}");
    List<DeviceInfo> cameras = Arrays.asList(back, front);

    assertThat(NTgCallsInterface.findCameraId(cameras, true)).isEqualTo(front.metadata);
    assertThat(NTgCallsInterface.findCameraId(cameras, false)).isEqualTo(back.metadata);

    DeviceInfo malformed = new DeviceInfo("Raw", "camera-0");
    assertThat(
      NTgCallsInterface.findCameraId(Collections.singletonList(malformed), true)
    ).isEqualTo("camera-0");
  }

  @Test
  public void voipFloatingLayoutAndTextureView_measureAndLayoutOnUiThread () {
    Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
      VoIPFloatingLayout layout = new VoIPFloatingLayout(context);
      VoIPTextureView textureView = new VoIPTextureView(context, false, false);
      layout.addView(textureView);

      int widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY);
      int heightSpec = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY);
      layout.measure(widthSpec, heightSpec);
      layout.layout(0, 0, 1080, 1920);

      assertThat(layout.getMeasuredWidth()).isEqualTo(1080);
      assertThat(layout.getMeasuredHeight()).isEqualTo(1920);
    });
  }
}
