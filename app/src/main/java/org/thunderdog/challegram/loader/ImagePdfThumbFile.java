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
package org.thunderdog.challegram.loader;

import org.drinkless.tdlib.TdApi;
import org.thunderdog.challegram.telegram.Tdlib;

public class ImagePdfThumbFile extends ImageFile {
  public ImagePdfThumbFile (Tdlib tdlib, TdApi.File file) {
    super(tdlib, file);
  }

  @Override
  public String buildImageKey () {
    StringBuilder b = buildStandardKey(new StringBuilder("pdf_"));
    if (getSize() > 0) {
      b.append(':');
      b.append(getSize());
    }
    b.append(':');
    b.append(file.local.path);
    return b.toString();
  }

  @Override
  public byte getType () {
    return TYPE_PDF_THUMB;
  }
}
