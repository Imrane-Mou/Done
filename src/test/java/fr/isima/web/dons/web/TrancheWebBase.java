package fr.isima.web.dons.web;

import fr.isima.web.dons.config.ConfigurationSecurite;
import fr.isima.web.dons.config.ProprietesApplication;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.securite.CookieJeton;
import fr.isima.web.dons.securite.GestionnaireAccesRefuse;
import fr.isima.web.dons.securite.PointEntreeNegocie;
import fr.isima.web.dons.securite.ServiceDetailsUtilisateur;
import fr.isima.web.dons.securite.ServiceJeton;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.web.support.EcrivainProbleme;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Base des tests de tranche web ({@code @WebMvcTest}) : vraie chaîne de sécurité,
 * services simulés. Les sous-classes déclarent {@code @WebMvcTest(ControleurX.class)}.
 */
@ActiveProfiles("test")
@EnableConfigurationProperties(ProprietesApplication.class)
@Import({ConfigurationSecurite.class, CookieJeton.class, PointEntreeNegocie.class,
        GestionnaireAccesRefuse.class, EcrivainProbleme.class})
public abstract class TrancheWebBase {

    @Autowired
    protected MockMvc mvc;

    @MockitoBean
    protected ServiceJeton serviceJeton;

    @MockitoBean
    protected ServiceDetailsUtilisateur serviceDetails;

    protected static <T> T avecId(T entite, Long id) {
        ReflectionTestUtils.setField(entite, "id", id);
        return entite;
    }

    /** Catégorie « persistée » : identifiant et version, comme lue en base. */
    protected static Categorie categorie(long id, String nom) {
        Categorie categorie = avecId(new Categorie(nom, null, null), id);
        ReflectionTestUtils.setField(categorie, "version", 0L);
        return categorie;
    }

    protected static Utilisateur utilisateur(long id, String pseudo) {
        return avecId(new Utilisateur(pseudo, pseudo + "@exemple.fr", "hash", "Compte " + pseudo), id);
    }

    protected static UtilisateurAuthentifie principal(Utilisateur utilisateur) {
        return UtilisateurAuthentifie.depuis(utilisateur);
    }
}
