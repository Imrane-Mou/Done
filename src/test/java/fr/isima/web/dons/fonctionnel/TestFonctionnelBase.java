package fr.isima.web.dons.fonctionnel;

import fr.isima.web.dons.FabriqueDonnees;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.securite.ServiceJeton;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

/**
 * Base des tests fonctionnels : application complète (profil {@code test}),
 * MockMvc, une transaction annulée par test.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@Import(FabriqueDonnees.class)
public abstract class TestFonctionnelBase {

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected FabriqueDonnees fabrique;

    @Autowired
    protected ServiceJeton serviceJeton;

    @Autowired
    protected DepotUtilisateur depotUtilisateur;

    /** Jeton valide pour un utilisateur existant (sans passer par le mot de passe). */
    protected String jetonPour(String pseudo) {
        return serviceJeton.emettre(depotUtilisateur.findByPseudo(pseudo).orElseThrow());
    }

    /** ETag courant de la représentation HAL d'une ressource, lue par l'utilisateur donné. */
    protected String etag(String url, String pseudo) throws Exception {
        return mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get(url)
                        .accept("application/hal+json")
                        .header(org.springframework.http.HttpHeaders.AUTHORIZATION, bearer(pseudo)))
                .andReturn().getResponse().getHeader(org.springframework.http.HttpHeaders.ETAG);
    }

    /** Valeur d'en-tête {@code Authorization} pour l'utilisateur. */
    protected String bearer(String pseudo) {
        return "Bearer " + jetonPour(pseudo);
    }
}
