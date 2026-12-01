package au.org.ala.pipelines.interpreters;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import au.org.ala.names.ws.api.NameUsageMatch;
import java.util.HashMap;
import java.util.Map;
import org.gbif.dwc.terms.DwcTerm;
import org.gbif.dwc.terms.GbifTerm;
import org.gbif.pipelines.io.avro.ExtendedRecord;
import org.junit.Test;

public class TaxonIdMatchTest {

  private static ExtendedRecord record(Map<String, String> terms) {
    return ExtendedRecord.newBuilder().setId("1").setCoreTerms(terms).build();
  }

  private static NameUsageMatch idMatch(String name) {
    return NameUsageMatch.builder()
        .success(true)
        .matchType("taxonIdMatch")
        .scientificName(name)
        .build();
  }

  @Test
  public void prefersGbifAcceptedTaxonKey() {
    Map<String, String> terms = new HashMap<>();
    terms.put(DwcTerm.acceptedNameUsageID.qualifiedName(), "urn:publisher:1");
    terms.put(GbifTerm.acceptedTaxonKey.qualifiedName(), "5330580");
    assertEquals("5330580", ALATaxonomyInterpreter.taxonIdToMatch(record(terms), null));

    terms.remove(GbifTerm.acceptedTaxonKey.qualifiedName());
    assertEquals("urn:publisher:1", ALATaxonomyInterpreter.taxonIdToMatch(record(terms), null));
  }

  @Test
  public void acceptsIdMatchWithTheSameGenus() {
    Map<String, String> terms = new HashMap<>();
    terms.put(GbifTerm.acceptedScientificName.qualifiedName(), "Arum maculatum L.");
    assertTrue(
        ALATaxonomyInterpreter.idMatchAgreesWithName(idMatch("Arum maculatum"), record(terms)));
  }

  @Test
  public void rejectsIdMatchOfAnUnrelatedTaxon() {
    Map<String, String> terms = new HashMap<>();
    terms.put(DwcTerm.scientificName.qualifiedName(), "Chironomidae");
    assertFalse(ALATaxonomyInterpreter.idMatchAgreesWithName(idMatch("Arneria"), record(terms)));
  }

  @Test
  public void ignoresNameMatches() {
    NameUsageMatch nameMatch =
        NameUsageMatch.builder()
            .success(true)
            .matchType("exactMatch")
            .scientificName("Arneria")
            .build();
    Map<String, String> terms = new HashMap<>();
    terms.put(DwcTerm.scientificName.qualifiedName(), "Chironomidae");
    assertTrue(ALATaxonomyInterpreter.idMatchAgreesWithName(nameMatch, record(terms)));
  }
}
