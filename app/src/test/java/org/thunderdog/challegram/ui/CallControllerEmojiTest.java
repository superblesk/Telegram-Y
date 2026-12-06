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

import org.junit.Test;

public class CallControllerEmojiTest {
  @Test
  public void formatEncryptionEmojis_joinsWithDoubleSpacesAndSkipsEmpty () {
    assertThat(CallController.formatEncryptionEmojis(null)).isEmpty();
    assertThat(CallController.formatEncryptionEmojis(new String[0])).isEmpty();
    assertThat(CallController.formatEncryptionEmojis(new String[] {"🔒", "🔑", "🚀", "🌍"}))
      .isEqualTo("🔒  🔑  🚀  🌍");
    assertThat(CallController.formatEncryptionEmojis(new String[] {"🔒", "", null, "🌍"}))
      .isEqualTo("🔒  🌍");
  }

  @Test
  public void canInteractWithEmoji_blocksHiddenFadedOrExpandedStates () {
    assertThat(CallController.canInteractWithEmoji(true, false, 1f, 0f)).isTrue();
    assertThat(CallController.canInteractWithEmoji(true, false, 0.5f, 0f)).isTrue();
    assertThat(CallController.canInteractWithEmoji(false, false, 1f, 0f)).isFalse();
    assertThat(CallController.canInteractWithEmoji(true, true, 1f, 0f)).isFalse();
    assertThat(CallController.canInteractWithEmoji(true, false, 0.49f, 0f)).isFalse();
    assertThat(CallController.canInteractWithEmoji(true, false, 1f, 0.25f)).isFalse();
  }

  @Test
  public void shouldShowEmojiTooltip_requiresFocusVisibleUnexpandedAndText () {
    assertThat(
      CallController.shouldShowEmojiTooltip(true, false, true, true, false, false, "🔒  🔑")
    ).isTrue();
    assertThat(
      CallController.shouldShowEmojiTooltip(false, false, true, true, false, false, "🔒  🔑")
    ).isFalse();
    assertThat(
      CallController.shouldShowEmojiTooltip(true, true, true, true, false, false, "🔒  🔑")
    ).isFalse();
    assertThat(
      CallController.shouldShowEmojiTooltip(true, false, false, true, false, false, "🔒  🔑")
    ).isFalse();
    assertThat(
      CallController.shouldShowEmojiTooltip(true, false, true, false, false, false, "🔒  🔑")
    ).isFalse();
    assertThat(
      CallController.shouldShowEmojiTooltip(true, false, true, true, true, false, "🔒  🔑")
    ).isFalse();
    assertThat(
      CallController.shouldShowEmojiTooltip(true, false, true, true, false, true, "🔒  🔑")
    ).isFalse();
    assertThat(
      CallController.shouldShowEmojiTooltip(true, false, true, true, false, false, "")
    ).isFalse();
    assertThat(
      CallController.shouldShowEmojiTooltip(true, false, true, true, false, false, null)
    ).isFalse();
  }
}
