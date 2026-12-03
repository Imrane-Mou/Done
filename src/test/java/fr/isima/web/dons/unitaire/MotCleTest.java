package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.domaine.RegleMetierException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MotCleTest {

    @ParameterizedTest(name = "« {0} » → « {1} »")
    @CsvSource(delimiter = '|', value = {
            "velo                 | velo",
            "Vélo                 | velo",
            "VÉLO                 | velo",
            "'  À Réparer ! '     | a-reparer",
            "Jeux vidéo           | jeux-video",
            "jeux   vidéo         | jeux-video",
            "Hi-Fi                | hi-fi",
            "Œuvre d'art          | oeuvre-d-art",
            "électro-ménager      | electro-menager",
            "--bricolage--        | bricolage",
            "Noël 2026            | noel-2026"
    })
    void normaliser_formesDiverses_formeCanonique(String brut, String attendu) {
        assertThat(MotCle.normaliser(brut)).isEqualTo(attendu);
    }

    @Test
    void normaliser_nullOuBlanc_chaineVide() {
        assertThat(MotCle.normaliser(null)).isEmpty();
        assertThat(MotCle.normaliser("   ")).isEmpty();
        assertThat(MotCle.normaliser("!?;")).isEmpty();
    }

    @Test
    void normaliser_formeDejaNormalisee_inchangee() {
        String normalise = MotCle.normaliser("Loisirs Créatifs");
        assertThat(MotCle.normaliser(normalise)).isEqualTo(normalise);
    }

    @Test
    void constructeur_libelleBrut_stockeNormalise() {
        assertThat(new MotCle("Puériculture").getLibelle()).isEqualTo("puericulture");
    }

    @Test
    void constructeur_tropCourtApresNormalisation_regleMetier() {
        assertThatThrownBy(() -> new MotCle("é!")).isInstanceOf(RegleMetierException.class);
    }

    @Test
    void constructeur_tropLong_regleMetier() {
        assertThatThrownBy(() -> new MotCle("a".repeat(31))).isInstanceOf(RegleMetierException.class);
    }
}
