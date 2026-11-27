package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.Zone;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ZoneTest {

    @ParameterizedTest(name = "{0} → {1}")
    @CsvSource({
            "63000, 63",
            "01000, 01",
            "75011, 75",
            "03200, 03",
            // Corse
            "20000, 2A",
            "20190, 2A",
            "20200, 2B",
            "20600, 2B",
            // Outre-mer
            "97100, 971",
            "97200, 972",
            "97300, 973",
            "97400, 974",
            "97600, 976",
            "98800, 988"
    })
    void deriverDepartement_codePostal_departementAttendu(String codePostal, String departement) {
        assertThat(new Zone(codePostal, "Ville").getDepartement()).isEqualTo(departement);
    }

    @Test
    void constructeur_espaces_nettoyes() {
        Zone zone = new Zone(" 63000 ", "  Clermont-Ferrand ");
        assertThat(zone.getCodePostal()).isEqualTo("63000");
        assertThat(zone.getVille()).isEqualTo("Clermont-Ferrand");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "6300", "630000", "63A00"})
    void constructeur_codePostalInvalide_regleMetier(String codePostal) {
        assertThatThrownBy(() -> new Zone(codePostal, "Ville")).isInstanceOf(RegleMetierException.class);
    }

    @Test
    void constructeur_villeAbsente_regleMetier() {
        assertThatThrownBy(() -> new Zone("63000", " ")).isInstanceOf(RegleMetierException.class);
    }

    @Test
    void egalite_memesValeurs_egales() {
        assertThat(new Zone("63000", "Clermont-Ferrand")).isEqualTo(new Zone("63000", "Clermont-Ferrand"));
    }
}
