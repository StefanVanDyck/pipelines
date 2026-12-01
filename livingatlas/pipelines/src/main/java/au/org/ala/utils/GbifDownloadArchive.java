package au.org.ala.utils;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.Enumeration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.IOUtils;

/**
 * Prepares a GBIF occurrence download (DWCA format) for loading.
 *
 * <p>Such an archive holds GBIF's interpreted records as the core ({@code occurrence.txt}), the
 * publisher's original records as an extension ({@code verbatim.txt}) and further extensions such
 * as {@code multimedia.txt}. The original records duplicate the core, roughly doubling the data, so
 * they are left out. Everything else, including the multimedia extension, is kept.
 */
@Slf4j
@NoArgsConstructor(access = AccessLevel.PRIVATE)
public class GbifDownloadArchive {

  static final String META_FILE = "meta.xml";
  static final String VERBATIM_FILE = "verbatim.txt";

  private static final Pattern EXTENSION_BLOCK =
      Pattern.compile("\\s*<extension\\b.*?</extension>", Pattern.DOTALL);

  /**
   * Extracts the archive into targetDir without the verbatim extension.
   *
   * @return the directory to read the archive from
   * @throws IllegalArgumentException if the archive does not look like a GBIF download
   */
  public static File extractWithoutVerbatim(File zip, File targetDir) throws IOException {
    FileUtils.deleteDirectory(targetDir);
    FileUtils.forceMkdir(targetDir);
    try (ZipFile zipFile = new ZipFile(zip)) {
      ZipEntry metaEntry = zipFile.getEntry(META_FILE);
      if (metaEntry == null || zipFile.getEntry(VERBATIM_FILE) == null) {
        throw new IllegalArgumentException(
            zip + " is not a GBIF download: it has no " + META_FILE + " or " + VERBATIM_FILE);
      }
      String meta;
      try (InputStream in = zipFile.getInputStream(metaEntry)) {
        meta = IOUtils.toString(in, StandardCharsets.UTF_8);
      }
      Files.write(
          new File(targetDir, META_FILE).toPath(),
          removeExtension(meta, VERBATIM_FILE).getBytes(StandardCharsets.UTF_8));

      Enumeration<? extends ZipEntry> entries = zipFile.entries();
      while (entries.hasMoreElements()) {
        ZipEntry entry = entries.nextElement();
        String name = entry.getName();
        if (entry.isDirectory() || META_FILE.equals(name) || VERBATIM_FILE.equals(name)) {
          continue;
        }
        File target = new File(targetDir, name);
        if (!target.getCanonicalPath().startsWith(targetDir.getCanonicalPath() + File.separator)) {
          throw new IOException("Zip entry outside the target directory: " + name);
        }
        FileUtils.forceMkdirParent(target);
        try (InputStream in = zipFile.getInputStream(entry)) {
          Files.copy(in, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
      }
    }
    log.info("Extracted GBIF download {} to {} without {}", zip, targetDir, VERBATIM_FILE);
    return targetDir;
  }

  /** Removes the extension block whose location is the given file from a meta.xml document. */
  static String removeExtension(String meta, String location) {
    Matcher matcher = EXTENSION_BLOCK.matcher(meta);
    StringBuilder result = new StringBuilder();
    boolean removed = false;
    while (matcher.find()) {
      boolean isTarget = matcher.group().contains("<location>" + location + "</location>");
      matcher.appendReplacement(result, isTarget ? "" : Matcher.quoteReplacement(matcher.group()));
      removed |= isTarget;
    }
    matcher.appendTail(result);
    if (!removed) {
      throw new IllegalArgumentException(META_FILE + " has no extension located at " + location);
    }
    return result.toString();
  }
}
