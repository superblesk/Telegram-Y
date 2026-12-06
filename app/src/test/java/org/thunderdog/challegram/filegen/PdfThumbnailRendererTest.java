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
package org.thunderdog.challegram.filegen;

import static com.google.common.truth.Truth.assertThat;

import org.drinkless.tdlib.TdApi;
import org.junit.Test;
import org.thunderdog.challegram.loader.ImageFile;
import org.thunderdog.challegram.loader.ImagePdfThumbFile;

public class PdfThumbnailRendererTest {
  @Test
  public void resolveSource_returnsOriginalPathWhenNoContentUri () {
    assertThat(PdfThumbnailRenderer.resolveSource("/sdcard/doc.pdf", null))
      .isEqualTo("/sdcard/doc.pdf");
    assertThat(PdfThumbnailRenderer.resolveSource("/sdcard/doc.pdf", ""))
      .isEqualTo("/sdcard/doc.pdf");
    assertThat(PdfThumbnailRenderer.resolveSource("/sdcard/doc.pdf", "pdthumb320"))
      .isEqualTo("/sdcard/doc.pdf");
  }

  @Test
  public void resolveSource_extractsContentUriFromConversion () {
    assertThat(
      PdfThumbnailRenderer.resolveSource(
        "report.pdf",
        "content://com.android.providers.downloads.documents/document/42,1024_1700000000"
      )
    ).isEqualTo("content://com.android.providers.downloads.documents/document/42");

    assertThat(
      PdfThumbnailRenderer.resolveSource(
        "report.pdf",
        "pdthumb320content://com.android.providers.downloads.documents/document/42,1024_1700000000"
      )
    ).isEqualTo("content://com.android.providers.downloads.documents/document/42");

    assertThat(
      PdfThumbnailRenderer.resolveSource(
        "report.pdf",
        "pdthumbcontent://com.google.docs/doc/a,b,c,0_1700000000"
      )
    ).isEqualTo("content://com.google.docs/doc/a,b,c");

    assertThat(
      PdfThumbnailRenderer.resolveSource(
        "report.pdf",
        "pdthumb320content://com.example.provider/file/1"
      )
    ).isEqualTo("content://com.example.provider/file/1");
  }

  @Test
  public void fit_scalesPortraitLandscapeAndExtremePages () {
    assertThat(PdfThumbnailRenderer.fit(595, 842, 320))
      .isEqualTo(new int[] {226, 320});
    assertThat(PdfThumbnailRenderer.fit(842, 595, 320))
      .isEqualTo(new int[] {320, 226});
    assertThat(PdfThumbnailRenderer.fit(595, 842, 90))
      .isEqualTo(new int[] {64, 90});
    assertThat(PdfThumbnailRenderer.fit(10000, 10, 320))
      .isEqualTo(new int[] {320, 1});
    assertThat(PdfThumbnailRenderer.fit(72, 72, 320))
      .isEqualTo(new int[] {320, 320});
  }

  @Test
  public void fit_rejectsNonPositiveDimensionsOrResolution () {
    assertThat(PdfThumbnailRenderer.fit(0, 842, 320)).isNull();
    assertThat(PdfThumbnailRenderer.fit(595, 0, 320)).isNull();
    assertThat(PdfThumbnailRenderer.fit(0, 0, 320)).isNull();
    assertThat(PdfThumbnailRenderer.fit(-10, -5, 320)).isNull();
    assertThat(PdfThumbnailRenderer.fit(595, 842, 0)).isNull();
    assertThat(PdfThumbnailRenderer.fit(595, 842, -320)).isNull();
  }

  @Test
  public void centerCropTransform_computesExpectedScaleAndOffsets () {
    float[] portrait = PdfThumbnailRenderer.centerCropTransform(400, 800, 144);
    assertThat(portrait).isNotNull();
    assertThat(portrait[0]).isWithin(0.0001f).of(144f / 400f);
    assertThat(portrait[1]).isWithin(0.0001f).of(0f);
    assertThat(portrait[2]).isWithin(0.0001f).of(-72f);

    float[] landscape = PdfThumbnailRenderer.centerCropTransform(800, 400, 144);
    assertThat(landscape).isNotNull();
    assertThat(landscape[0]).isWithin(0.0001f).of(144f / 400f);
    assertThat(landscape[1]).isWithin(0.0001f).of(-72f);
    assertThat(landscape[2]).isWithin(0.0001f).of(0f);

    float[] square = PdfThumbnailRenderer.centerCropTransform(200, 200, 100);
    assertThat(square).isNotNull();
    assertThat(square[0]).isWithin(0.0001f).of(0.5f);
    assertThat(square[1]).isWithin(0.0001f).of(0f);
    assertThat(square[2]).isWithin(0.0001f).of(0f);
  }

  @Test
  public void centerCropTransform_rejectsNonPositiveInputs () {
    assertThat(PdfThumbnailRenderer.centerCropTransform(0, 842, 144)).isNull();
    assertThat(PdfThumbnailRenderer.centerCropTransform(595, 0, 144)).isNull();
    assertThat(PdfThumbnailRenderer.centerCropTransform(595, 842, 0)).isNull();
    assertThat(PdfThumbnailRenderer.centerCropTransform(-10, 842, 144)).isNull();
    assertThat(PdfThumbnailRenderer.centerCropTransform(595, 842, -144)).isNull();
  }

  @Test
  public void sha256Hex_producesExpectedDigest () {
    assertThat(PdfThumbnailRenderer.sha256Hex(""))
      .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    String first = PdfThumbnailRenderer.sha256Hex("/sdcard/a.pdf#100#200#144#sq");
    String second = PdfThumbnailRenderer.sha256Hex("/sdcard/a.pdf#100#201#144#sq");
    assertThat(first).hasLength(64);
    assertThat(first).isNotEqualTo(second);
  }

  @Test
  public void containsPdfHeader_detectsValidAndInvalidBuffers () {
    byte[] standard = "%PDF-1.7\n".getBytes();
    assertThat(PdfThumbnailRenderer.containsPdfHeader(standard, standard.length)).isTrue();

    byte[] withPrefix = "\uFEFF  %PDF-1.4\n".getBytes();
    assertThat(PdfThumbnailRenderer.containsPdfHeader(withPrefix, withPrefix.length)).isTrue();

    byte[] invalid = "not a valid pdf".getBytes();
    assertThat(PdfThumbnailRenderer.containsPdfHeader(invalid, invalid.length)).isFalse();

    byte[] truncated = "%PDF".getBytes();
    assertThat(PdfThumbnailRenderer.containsPdfHeader(truncated, truncated.length)).isFalse();
    assertThat(PdfThumbnailRenderer.containsPdfHeader(null, 10)).isFalse();
  }

  @Test
  public void makeConversion_formatsPdfThumbPrefixAndResolution () {
    assertThat(ThumbGenerationInfo.makeConversion(ThumbGenerationInfo.TYPE_PDF, null, 320))
      .isEqualTo("pdthumb320");
    assertThat(
      ThumbGenerationInfo.makeConversion(
        ThumbGenerationInfo.TYPE_PDF,
        null,
        TdlibFileGenerationManager.SMALL_THUMB_RESOLUTION
      )
    ).isEqualTo("pdthumb");
    assertThat(
      ThumbGenerationInfo.makeConversion(
        ThumbGenerationInfo.TYPE_PDF,
        "content://provider/doc/1,512_12345",
        320
      )
    ).isEqualTo("pdthumb320content://provider/doc/1,512_12345");
  }

  @Test
  public void imagePdfThumbFile_hasExpectedTypeAndKey () {
    TdApi.LocalFile local = new TdApi.LocalFile(
      "/sdcard/Download/sample.pdf",
      true,
      true,
      false,
      true,
      0,
      1024,
      1024
    );
    TdApi.RemoteFile remote = new TdApi.RemoteFile("", "", false, true, 1024);
    TdApi.File file = new TdApi.File(42, 1024, 1024, local, remote);
    ImagePdfThumbFile thumb = new ImagePdfThumbFile(null, file);
    thumb.setSize(240);

    assertThat(thumb.getType()).isEqualTo(ImageFile.TYPE_PDF_THUMB);
    assertThat(thumb.buildImageKey()).contains("pdf_");
    assertThat(thumb.buildImageKey()).contains(":240:/sdcard/Download/sample.pdf");
  }
}
