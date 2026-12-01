package au.org.ala.pipelines.options;

import org.apache.beam.sdk.io.aws2.options.S3Options;
import org.apache.beam.sdk.options.Default;
import org.apache.beam.sdk.options.Description;
import org.gbif.pipelines.common.beam.options.InterpretationPipelineOptions;

/** Options for running DwCA to Verbatim AVRO pipelines. */
public interface DwcaToVerbatimPipelineOptions extends InterpretationPipelineOptions, S3Options {

  @Description(
      "The archive is a GBIF occurrence download: load GBIF's interpreted records and their "
          + "extensions, but skip the verbatim.txt copy of the original records")
  @Default.Boolean(false)
  Boolean getGbifDownload();

  void setGbifDownload(Boolean gbifDownload);
}
