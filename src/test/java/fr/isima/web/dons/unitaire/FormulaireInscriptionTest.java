package fr.isima.web.dons.unitaire;

import fr.isima.web.dons.web.utilisateur.FormulaireInscription;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Limite de BCrypt : 72 octets UTF-8, et non 72 caractères. */
class FormulaireInscriptionTest {

    private static final ValidatorFactory FABRIQUE = Validation.buildDefaultValidatorFactory();
    private static final Validator VALIDATEUR = FABRIQUE.getValidator();

    @AfterAll
    static void fermer() {
        FABRIQUE.close();
    }

    private static List<String> champsInvalides(String motDePasse) {
        FormulaireInscription formulaire = new FormulaireInscription();
        formulaire.setPseudo("lucie");
        formulaire.setEmail("lucie@exemple.fr");
        formulaire.setNomAffichage("Lucie");
        formulaire.setMotDePasse(motDePasse);
        return VALIDATEUR.validate(formulaire).stream()
                .map(ConstraintViolation::getPropertyPath).map(Object::toString).toList();
    }

    @Test
    void motDePasse_jusqua72OctetsAccepte() {
        assertThat(champsInvalides("a".repeat(72))).isEmpty();
        assertThat(champsInvalides("é".repeat(36))).isEmpty();   // 36 caractères, 72 octets
        assertThat(champsInvalides("😀".repeat(18))).isEmpty();  // 4 octets chacun : 72 octets
    }

    @Test
    void motDePasse_auDelaDe72Octets_refuseMemeSousLes72Caracteres() {
        assertThat(champsInvalides("é".repeat(36) + "a")).containsExactly("motDePasse");  // 37 caractères, 73 octets
        assertThat(champsInvalides("é".repeat(40))).containsExactly("motDePasse");        // 40 caractères, 80 octets
    }
}
