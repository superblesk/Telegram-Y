/*
 * This file is a part of Telegram Y
 * Copyright © 2014 (theblesk286@gmail.com)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * File created on 06/12/2026
 */
package org.thunderdog.challegram.ui;

import static com.google.common.truth.Truth.assertThat;

import android.content.Context;
import android.view.View;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.thunderdog.challegram.emoji.Emoji;
import org.thunderdog.challegram.widget.EmojiTextView;

@RunWith(AndroidJUnit4.class)
public class CallEmojiInstrumentedTest {
  @Test
  public void replaceEmojiAndMeasureEmojiTextView_succeeds () {
    Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    String formatted = CallController.formatEncryptionEmojis(new String[] {"🔒", "🔑", "🚀", "🌍"});
    CharSequence replaced = Emoji.instance().replaceEmoji(formatted);
    assertThat(replaced).isNotNull();
    assertThat(replaced.length()).isGreaterThan(0);

    InstrumentationRegistry.getInstrumentation().runOnMainSync(() -> {
      EmojiTextView view = new EmojiTextView(context);
      view.setSingleLine(true);
      view.setText(replaced);
      view.measure(
        View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.AT_MOST),
        View.MeasureSpec.makeMeasureSpec(200, View.MeasureSpec.AT_MOST)
      );
      view.layout(0, 0, view.getMeasuredWidth(), view.getMeasuredHeight());
      assertThat(view.getMeasuredWidth()).isGreaterThan(0);
      assertThat(view.getMeasuredHeight()).isGreaterThan(0);
    });
  }
}
