package fr.isima.web.dons.fonctionnel;

import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.function.Supplier;

/**
 * Tests fonctionnels dont les requêtes valident réellement leur transaction —
 * indispensable pour les écouteurs {@code AFTER_COMMIT} (notifications). Les
 * données de chaque test sont supprimées ensuite.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
public abstract class TestFonctionnelSansTransaction extends TestFonctionnelBase {

    /** Ordre compatible avec les clés étrangères ; les mots-clés de référence sont conservés. */
    private static final String[] TABLES = {
            "notification", "message", "conversation", "favori", "recherche_mot_cle", "recherche_etat",
            "recherche_sauvegardee", "avis", "signalement", "blocage_utilisateur", "annonce_mot_cle",
            "photo_contenu", "photo", "annonce", "lot", "utilisateur_role", "utilisateur"
    };

    /** Les catégories de la migration V6 (identifiants 1 à 28) sont conservées. */
    private static final long DERNIERE_CATEGORIE_DE_REFERENCE = 28;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager gestionnaireTransactions;

    protected <T> T enTransaction(Supplier<T> action) {
        return new TransactionTemplate(gestionnaireTransactions).execute(statut -> action.get());
    }

    protected void enTransaction(Runnable action) {
        new TransactionTemplate(gestionnaireTransactions).executeWithoutResult(statut -> action.run());
    }

    protected int compter(String table) {
        Integer nombre = jdbc.queryForObject("select count(*) from " + table, Integer.class);
        return nombre == null ? 0 : nombre;
    }

    @AfterEach
    void nettoyer() {
        for (String table : TABLES) {
            jdbc.update("delete from " + table);
        }
        // Catégories créées par un test : les sous-catégories d'abord (clé étrangère vers la parente).
        jdbc.update("delete from categorie where categorie_parent_id > ?", DERNIERE_CATEGORIE_DE_REFERENCE);
        jdbc.update("delete from categorie where id > ?", DERNIERE_CATEGORIE_DE_REFERENCE);
    }
}
