/*
 * This file is a part of Telegram X
 * Copyright © 2014 (tgx-android@pm.me)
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
package org.thunderdog.challegram.filegen;

import android.graphics.Bitmap;
import android.graphics.Color;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.util.LruCache;

import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.thunderdog.challegram.Log;
import org.thunderdog.challegram.tool.UI;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;

@RequiresApi(Build.VERSION_CODES.LOLLIPOP)
public final class PdfThumbnailRenderer {
  private static final LruCache<String, int[]> PAGE_SIZE_CACHE = new LruCache<>(16);

  private PdfThumbnailRenderer () {
  }

  public static String resolveSource (String originalPath, @Nullable String conversion) {
    if (conversion != null) {
      int uriStart = conversion.indexOf("content://");
      if (uriStart != -1) {
        int uriEnd = conversion.lastIndexOf(',');
        return uriEnd > uriStart ?
          conversion.substring(uriStart, uriEnd) :
          conversion.substring(uriStart);
      }
    }
    return originalPath;
  }

  public static void preloadSize (String path) {
    getPageSize(path);
  }

  @Nullable
  public static int[] getSize (String path, int resolution) {
    int[] pageSize = getPageSize(path);
    return pageSize != null ? fit(pageSize[0], pageSize[1], resolution) : null;
  }

  @Nullable
  public static Bitmap render (String path, int resolution) {
    return readFirstPage(path, resolution, null);
  }

  @Nullable
  private static int[] getPageSize (String path) {
    String key = cacheKey(path);
    int[] cached = PAGE_SIZE_CACHE.get(key);
    if (cached != null) {
      return cached;
    }
    int[] pageSize = new int[2];
    readFirstPage(path, 0, pageSize);
    if (pageSize[0] > 0 && pageSize[1] > 0) {
      PAGE_SIZE_CACHE.put(key, pageSize);
      return pageSize;
    }
    return null;
  }

  private static String cacheKey (String path) {
    if (path.startsWith("content://")) {
      return path;
    }
    File file = toFile(path);
    return file.getPath() + '#' + file.lastModified() + '#' + file.length();
  }

  private static File toFile (String path) {
    if (path.startsWith("file://")) {
      String uriPath = Uri.parse(path).getPath();
      if (uriPath != null && !uriPath.isEmpty()) {
        return new File(uriPath);
      }
      return new File(path.substring("file://".length()));
    }
    return new File(path);
  }

  // Synchronized because Android 5.0–7.1 JNI wrapper around libpdfium is not thread-safe
  @Nullable
  private static synchronized Bitmap readFirstPage (
    String path,
    int resolution,
    @Nullable int[] outPageSize
  ) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      try (
        ParcelFileDescriptor descriptor = open(path);
        android.graphics.pdf.PdfRenderer renderer =
          new android.graphics.pdf.PdfRenderer(descriptor)
      ) {
        if (renderer.getPageCount() <= 0) {
          return null;
        }
        try (android.graphics.pdf.PdfRenderer.Page page = renderer.openPage(0)) {
          int pageWidth = page.getWidth();
          int pageHeight = page.getHeight();
          if (outPageSize != null) {
            outPageSize[0] = pageWidth;
            outPageSize[1] = pageHeight;
          }
          if (resolution <= 0) {
            return null;
          }
          int[] size = fit(pageWidth, pageHeight, resolution);
          if (size == null) {
            return null;
          }
          Bitmap bitmap = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
          try {
            bitmap.eraseColor(Color.WHITE);
            page.render(
              bitmap,
              null,
              null,
              android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
            );
            return bitmap;
          } catch (RuntimeException e) {
            bitmap.recycle();
            throw e;
          }
        }
      } catch (IOException | RuntimeException e) {
        Log.w("Unable to read pdf page", e);
      }
    }
    return null;
  }

  private static ParcelFileDescriptor open (String path) throws IOException {
    if (!path.startsWith("content://")) {
      return ParcelFileDescriptor.open(toFile(path), ParcelFileDescriptor.MODE_READ_ONLY);
    }
    ParcelFileDescriptor descriptor =
      UI.getContext().getContentResolver().openFileDescriptor(Uri.parse(path), "r");
    if (descriptor == null) {
      throw new FileNotFoundException(path);
    }
    return descriptor;
  }

  @Nullable
  private static int[] fit (int width, int height, int resolution) {
    if (width <= 0 || height <= 0 || resolution <= 0) {
      return null;
    }
    float scale = (float) resolution / Math.max(width, height);
    return new int[] {
      Math.max(1, Math.round(width * scale)),
      Math.max(1, Math.round(height * scale))
    };
  }
}
