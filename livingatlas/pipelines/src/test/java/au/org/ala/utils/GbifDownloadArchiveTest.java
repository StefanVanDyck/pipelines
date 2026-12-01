package au.org.ala.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class GbifDownloadArchiveTest {

  private static final String META =
      "<archive xmlns=\"http://rs.tdwg.org/dwc/text/\">\n"
          + "  <core rowType=\"http://rs.tdwg.org/dwc/terms/Occurrence\">\n"
          + "    <files><location>occurrence.txt</location></files>\n"
          + "    <id index=\"0\"/>\n"
          + "  </core>\n"
          + "  <extension rowType=\"http://rs.tdwg.org/dwc/terms/Occurrence\">\n"
          + "    <files><location>verbatim.txt</location></files>\n"
          + "    <coreid index=\"0\"/>\n"
          + "  </extension>\n"
          + "  <extension rowType=\"http://rs.gbif.org/terms/1.0/Multimedia\">\n"
          + "    <files><location>multimedia.txt</location></files>\n"
          + "    <coreid index=\"0\"/>\n"
          + "  </extension>\n"
          + "</archive>\n";

  @Test
  public void removesOnlyTheVerbatimExtension() {
    String result = GbifDownloadArchive.removeExtension(META, "verbatim.txt");
    assertFalse(result.contains("verbatim.txt"));
    assertTrue(result.contains("<location>occurrence.txt</location>"));
    assertTrue(result.contains("<location>multimedia.txt</location>"));
    assertTrue(result.contains("http://rs.gbif.org/terms/1.0/Multimedia"));
  }

  @Test(expected = IllegalArgumentException.class)
  public void failsWhenThereIsNoVerbatimExtension() {
    GbifDownloadArchive.removeExtension(
        GbifDownloadArchive.removeExtension(META, "verbatim.txt"), "verbatim.txt");
  }
}
