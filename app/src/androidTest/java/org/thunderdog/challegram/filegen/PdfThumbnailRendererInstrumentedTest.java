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

import static com.google.common.truth.Truth.assertThat;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.os.Build;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

@RunWith(AndroidJUnit4.class)
public class PdfThumbnailRendererInstrumentedTest {
  private File tempDir;

  @Before
  public void setUp () {
    Assume.assumeTrue(Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP);
    Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    tempDir = new File(context.getCacheDir(), "pdf_thumb_tests");
    if (!tempDir.exists()) {
      assertThat(tempDir.mkdirs()).isTrue();
    }
  }

  private File createPdf (String name, int width, int height, int centerColor) throws IOException {
    File file = new File(tempDir, name);
    PdfDocument document = new PdfDocument();
    try {
      PdfDocument.PageInfo pageInfo = new PdfDocument.PageInfo.Builder(width, height, 1).create();
      PdfDocument.Page page = document.startPage(pageInfo);
      Canvas canvas = page.getCanvas();
      Paint paint = new Paint();
      paint.setColor(centerColor);
      canvas.drawRect(width * 0.25f, height * 0.25f, width * 0.75f, height * 0.75f, paint);
      document.finishPage(page);
      try (FileOutputStream out = new FileOutputStream(file)) {
        document.writeTo(out);
      }
    } finally {
      document.close();
    }
    return file;
  }

  @Test
  public void getSizeAndRender_validPortraitPdf () throws IOException {
    File pdf = createPdf("portrait.pdf", 595, 842, Color.RED);
    try {
      int[] size = PdfThumbnailRenderer.getSize(pdf.getAbsolutePath(), 320);
      assertThat(size).isEqualTo(new int[] {226, 320});

      int[] smallSize = PdfThumbnailRenderer.getSize(pdf.getAbsolutePath(), 90);
      assertThat(smallSize).isEqualTo(new int[] {64, 90});

      Bitmap bitmap = PdfThumbnailRenderer.render(pdf.getAbsolutePath(), 320);
      assertThat(bitmap).isNotNull();
      try {
        assertThat(bitmap.getConfig()).isEqualTo(Bitmap.Config.ARGB_8888);
        assertThat(bitmap.getWidth()).isEqualTo(226);
        assertThat(bitmap.getHeight()).isEqualTo(320);
        // Corner should be white background, center should be rendered red rectangle
        assertThat(bitmap.getPixel(2, 2)).isEqualTo(Color.WHITE);
        assertThat(Color.red(bitmap.getPixel(113, 160))).isGreaterThan(200);
      } finally {
        bitmap.recycle();
      }
    } finally {
      pdf.delete();
    }
  }

  @Test
  public void supportsFileSchemeUri () throws IOException {
    File pdf = createPdf("file_scheme.pdf", 400, 200, Color.BLUE);
    try {
      String fileUri = "file://" + pdf.getAbsolutePath();
      int[] size = PdfThumbnailRenderer.getSize(fileUri, 320);
      assertThat(size).isEqualTo(new int[] {320, 160});

      Bitmap bitmap = PdfThumbnailRenderer.render(fileUri, 320);
      assertThat(bitmap).isNotNull();
      try {
        assertThat(bitmap.getWidth()).isEqualTo(320);
        assertThat(bitmap.getHeight()).isEqualTo(160);
      } finally {
        bitmap.recycle();
      }
    } finally {
      pdf.delete();
    }
  }

  @Test
  public void corruptPdfDoesNotStickInCache () throws IOException {
    File file = new File(tempDir, "recover.pdf");
    try {
      try (FileOutputStream out = new FileOutputStream(file)) {
        out.write("not a valid pdf".getBytes());
      }
      assertThat(PdfThumbnailRenderer.getSize(file.getAbsolutePath(), 320)).isNull();
      assertThat(PdfThumbnailRenderer.render(file.getAbsolutePath(), 320)).isNull();

      createPdf("recover.pdf", 300, 600, Color.GREEN);
      assertThat(PdfThumbnailRenderer.getSize(file.getAbsolutePath(), 320))
        .isEqualTo(new int[] {160, 320});
    } finally {
      file.delete();
    }
  }

  @Test
  public void concurrentGetSizeAndRender_isThreadSafe () throws Exception {
    File pdf = createPdf("concurrent.pdf", 595, 842, Color.BLACK);
    ExecutorService executor = Executors.newFixedThreadPool(4);
    try {
      List<Callable<Boolean>> tasks = new ArrayList<>();
      for (int i = 0; i < 16; i++) {
        final int idx = i;
        tasks.add(() -> {
          if (idx % 2 == 0) {
            int[] size = PdfThumbnailRenderer.getSize(pdf.getAbsolutePath(), 320);
            return size != null && size[0] == 226 && size[1] == 320;
          } else {
            Bitmap bitmap = PdfThumbnailRenderer.render(pdf.getAbsolutePath(), 160);
            if (bitmap == null) {
              return false;
            }
            try {
              return bitmap.getWidth() == 113 && bitmap.getHeight() == 160;
            } finally {
              bitmap.recycle();
            }
          }
        });
      }
      List<Future<Boolean>> futures = executor.invokeAll(tasks);
      for (Future<Boolean> future : futures) {
        assertThat(future.get()).isTrue();
      }
    } finally {
      executor.shutdownNow();
      pdf.delete();
    }
  }

  @Test
  public void renderSquare_centerCropsAndUsesDiskCache () throws IOException {
    File pdf = createPdf("square_cache.pdf", 400, 800, Color.RED);
    File firstCacheFile = null;
    File secondCacheFile = null;
    try {
      Bitmap rendered = PdfThumbnailRenderer.renderSquare(pdf.getAbsolutePath(), 144);
      assertThat(rendered).isNotNull();
      try {
        assertThat(rendered.getWidth()).isEqualTo(144);
        assertThat(rendered.getHeight()).isEqualTo(144);
        assertThat(rendered.getPixel(2, 2)).isEqualTo(Color.WHITE);
        assertThat(Color.red(rendered.getPixel(72, 72))).isGreaterThan(200);
      } finally {
        rendered.recycle();
      }

      firstCacheFile = PdfThumbnailRenderer.getDiskCacheFile(pdf.getAbsolutePath(), 144, true);
      assertThat(firstCacheFile).isNotNull();
      assertThat(firstCacheFile.isFile()).isTrue();
      assertThat(firstCacheFile.length()).isGreaterThan(0L);

      // Overwrite the cached JPEG with a solid blue marker to prove the next call hits disk cache
      Bitmap marker = Bitmap.createBitmap(144, 144, Bitmap.Config.ARGB_8888);
      try {
        marker.eraseColor(Color.BLUE);
        try (FileOutputStream out = new FileOutputStream(firstCacheFile)) {
          assertThat(marker.compress(Bitmap.CompressFormat.JPEG, 90, out)).isTrue();
        }
      } finally {
        marker.recycle();
      }

      Bitmap fromCache = PdfThumbnailRenderer.renderSquare(pdf.getAbsolutePath(), 144);
      assertThat(fromCache).isNotNull();
      try {
        assertThat(fromCache.getWidth()).isEqualTo(144);
        assertThat(fromCache.getHeight()).isEqualTo(144);
        assertThat(Color.blue(fromCache.getPixel(72, 72))).isGreaterThan(200);
      } finally {
        fromCache.recycle();
      }

      // Modify source PDF metadata so cache key invalidates and re-renders fresh green content
      createPdf("square_cache.pdf", 600, 300, Color.GREEN);
      assertThat(pdf.setLastModified(pdf.lastModified() + 5_000L)).isTrue();
      secondCacheFile = PdfThumbnailRenderer.getDiskCacheFile(pdf.getAbsolutePath(), 144, true);
      assertThat(secondCacheFile).isNotNull();
      assertThat(secondCacheFile.getName()).isNotEqualTo(firstCacheFile.getName());

      Bitmap refreshed = PdfThumbnailRenderer.renderSquare(pdf.getAbsolutePath(), 144);
      assertThat(refreshed).isNotNull();
      try {
        assertThat(refreshed.getWidth()).isEqualTo(144);
        assertThat(refreshed.getHeight()).isEqualTo(144);
        assertThat(Color.green(refreshed.getPixel(72, 72))).isGreaterThan(200);
      } finally {
        refreshed.recycle();
      }
    } finally {
      pdf.delete();
      if (firstCacheFile != null) {
        firstCacheFile.delete();
      }
      if (secondCacheFile != null) {
        secondCacheFile.delete();
      }
    }
  }
}
