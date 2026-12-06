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
 * File created on 04/12/2026
 */
package org.thunderdog.challegram.filegen;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Matrix;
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
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

@RequiresApi(Build.VERSION_CODES.LOLLIPOP)
public final class PdfThumbnailRenderer {
  private static final LruCache<String, int[]> PAGE_SIZE_CACHE = new LruCache<>(16);
  private static final String DISK_CACHE_DIR_NAME = "pdf_thumbs";
  private static final int DISK_CACHE_JPEG_QUALITY = 85;
  private static final int DISK_CACHE_MAX_FILES = 200;
  private static final int DISK_CACHE_PRUNE_TARGET = 150;
  private static final int DISK_CACHE_PRUNE_INTERVAL = 20;
  private static final long DISK_CACHE_TOUCH_INTERVAL_MS = 60_000L;
  private static final char[] HEX_DIGITS = "0123456789abcdef".toCharArray();
  private static final Charset UTF_8 = Charset.forName("UTF-8");
  private static final AtomicInteger DISK_CACHE_WRITES = new AtomicInteger();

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
    return readFirstPage(path, resolution, false, null);
  }

  @Nullable
  public static Bitmap renderSquare (String path, int resolution) {
    if (resolution <= 0) {
      return null;
    }
    File cacheFile = getDiskCacheFile(path, resolution, true);
    if (cacheFile != null) {
      Bitmap cached = readDiskCache(cacheFile, resolution, resolution);
      if (cached != null) {
        return cached;
      }
    }
    Bitmap bitmap = readFirstPage(path, resolution, true, null);
    if (bitmap != null && cacheFile != null) {
      writeDiskCache(cacheFile, bitmap);
    }
    return bitmap;
  }

  @Nullable
  private static int[] getPageSize (String path) {
    String key = cacheKey(path);
    int[] cached = PAGE_SIZE_CACHE.get(key);
    if (cached != null) {
      return cached;
    }
    int[] pageSize = new int[2];
    readFirstPage(path, 0, false, pageSize);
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
    boolean centerCrop,
    @Nullable int[] outPageSize
  ) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      try (ParcelFileDescriptor descriptor = open(path)) {
        if (!hasPdfHeader(descriptor)) {
          return null;
        }
        try (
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
            Bitmap bitmap;
            Matrix matrix = null;
            if (centerCrop) {
              float[] transform = centerCropTransform(pageWidth, pageHeight, resolution);
              if (transform == null) {
                return null;
              }
              matrix = new Matrix();
              matrix.setScale(transform[0], transform[0]);
              matrix.postTranslate(transform[1], transform[2]);
              bitmap = Bitmap.createBitmap(resolution, resolution, Bitmap.Config.ARGB_8888);
            } else {
              int[] size = fit(pageWidth, pageHeight, resolution);
              if (size == null) {
                return null;
              }
              bitmap = Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888);
            }
            try {
              bitmap.eraseColor(Color.WHITE);
              page.render(
                bitmap,
                null,
                matrix,
                android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY
              );
              return bitmap;
            } catch (RuntimeException e) {
              bitmap.recycle();
              throw e;
            }
          }
        }
      } catch (IOException | RuntimeException e) {
        Log.w("Unable to read pdf page", e);
      }
    }
    return null;
  }

  private static boolean hasPdfHeader (ParcelFileDescriptor descriptor) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
      return false;
    }
    byte[] header = new byte[1024];
    try {
      int read = android.system.Os.pread(descriptor.getFileDescriptor(), header, 0, header.length, 0);
      return containsPdfHeader(header, read);
    } catch (android.system.ErrnoException | IOException e) {
      return false;
    }
  }

  static boolean containsPdfHeader (byte[] buffer, int length) {
    if (buffer == null || length < 5) {
      return false;
    }
    int limit = Math.min(length, buffer.length) - 4;
    for (int i = 0; i < limit; i++) {
      if (
        buffer[i] == '%' &&
        buffer[i + 1] == 'P' &&
        buffer[i + 2] == 'D' &&
        buffer[i + 3] == 'F' &&
        buffer[i + 4] == '-'
      ) {
        return true;
      }
    }
    return false;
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
  static File getDiskCacheFile (String path, int resolution, boolean centerCrop) {
    if (path == null || path.startsWith("content://") || resolution <= 0) {
      return null;
    }
    Context context = UI.getContext();
    if (context == null) {
      return null;
    }
    File source = toFile(path);
    if (!source.isFile()) {
      return null;
    }
    String rawKey = source.getPath() + '#' + source.lastModified() + '#' + source.length() +
      '#' + resolution + (centerCrop ? "#sq" : "");
    String hash = sha256Hex(rawKey);
    if (hash == null) {
      return null;
    }
    return new File(new File(context.getCacheDir(), DISK_CACHE_DIR_NAME), hash + ".jpg");
  }

  @Nullable
  private static Bitmap readDiskCache (File cacheFile, int expectedWidth, int expectedHeight) {
    if (!cacheFile.isFile()) {
      return null;
    }
    try {
      BitmapFactory.Options opts = new BitmapFactory.Options();
      opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
      Bitmap bitmap = BitmapFactory.decodeFile(cacheFile.getPath(), opts);
      if (bitmap == null) {
        cacheFile.delete();
        return null;
      }
      if (bitmap.getWidth() != expectedWidth || bitmap.getHeight() != expectedHeight) {
        bitmap.recycle();
        cacheFile.delete();
        return null;
      }
      long now = System.currentTimeMillis();
      if (now - cacheFile.lastModified() > DISK_CACHE_TOUCH_INTERVAL_MS) {
        cacheFile.setLastModified(now);
      }
      return bitmap;
    } catch (RuntimeException e) {
      cacheFile.delete();
      return null;
    }
  }

  private static void writeDiskCache (File cacheFile, Bitmap bitmap) {
    File cacheDir = cacheFile.getParentFile();
    if (cacheDir == null || (!cacheDir.isDirectory() && !cacheDir.mkdirs())) {
      return;
    }
    File tmpFile = new File(
      cacheDir,
      cacheFile.getName() + '.' + Thread.currentThread().getId() + ".tmp"
    );
    boolean compressed = false;
    try (FileOutputStream out = new FileOutputStream(tmpFile)) {
      compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, DISK_CACHE_JPEG_QUALITY, out);
    } catch (IOException | RuntimeException e) {
      tmpFile.delete();
      return;
    }
    if (!compressed || !tmpFile.renameTo(cacheFile)) {
      tmpFile.delete();
      return;
    }
    if (DISK_CACHE_WRITES.incrementAndGet() % DISK_CACHE_PRUNE_INTERVAL == 0) {
      pruneDiskCacheIfNeeded(cacheDir);
    }
  }

  private static void pruneDiskCacheIfNeeded (File cacheDir) {
    File[] files = cacheDir.listFiles();
    if (files == null || files.length <= DISK_CACHE_MAX_FILES) {
      return;
    }
    Arrays.sort(files, (a, b) -> {
      long la = a.lastModified();
      long lb = b.lastModified();
      return la < lb ? -1 : (la == lb ? 0 : 1);
    });
    int toDelete = files.length - DISK_CACHE_PRUNE_TARGET;
    long now = System.currentTimeMillis();
    for (int i = 0; i < files.length && toDelete > 0; i++) {
      File file = files[i];
      if (file.getName().endsWith(".tmp") && now - file.lastModified() < DISK_CACHE_TOUCH_INTERVAL_MS) {
        continue;
      }
      if (file.delete()) {
        toDelete--;
      }
    }
  }

  @Nullable
  static String sha256Hex (String input) {
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] bytes = digest.digest(input.getBytes(UTF_8));
      char[] chars = new char[bytes.length * 2];
      for (int i = 0; i < bytes.length; i++) {
        int b = bytes[i] & 0xFF;
        chars[i * 2] = HEX_DIGITS[b >>> 4];
        chars[i * 2 + 1] = HEX_DIGITS[b & 0x0F];
      }
      return new String(chars);
    } catch (NoSuchAlgorithmException e) {
      return null;
    }
  }

  @Nullable
  static float[] centerCropTransform (int width, int height, int size) {
    if (width <= 0 || height <= 0 || size <= 0) {
      return null;
    }
    float scale = (float) size / Math.min(width, height);
    float dx = (size - width * scale) * 0.5f;
    float dy = (size - height * scale) * 0.5f;
    return new float[] {scale, dx, dy};
  }

  @Nullable
  static int[] fit (int width, int height, int resolution) {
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
