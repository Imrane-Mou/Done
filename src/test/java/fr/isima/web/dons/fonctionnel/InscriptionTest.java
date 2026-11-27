package fr.isima.web.dons.fonctionnel;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Inscription ({@code POST /utilisateurs}) et profil public. */
class InscriptionTest extends TestFonctionnelBase {

    private static String inscription(String pseudo, String email) {
        return """
                {"pseudo":"%s","email":"%s","motDePasse":"un-mot-de-passe","nomAffichage":"Nouveau membre"}
                """.formatted(pseudo, email);
    }

    @Test
    void inscrire_donneesValides_201LocationEtHal() throws Exception {
        mvc.perform(post("/utilisateurs").contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON).content(inscription("Nouveau", "nouveau@exemple.fr")))
                .andExpect(status().isCreated())
                .andExpect(header().string(HttpHeaders.LOCATION, "http://localhost/utilisateurs/nouveau"))
                // application/json est un alias de HAL : même structure (_links), type demandé conservé
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.pseudo").value("nouveau"))
                .andExpect(jsonPath("$._links.self.href").value("http://localhost/utilisateurs/nouveau"))
                .andExpect(jsonPath("$.motDePasse").doesNotExist())
                .andExpect(jsonPath("$.motDePasseHash").doesNotExist())
                .andExpect(jsonPath("$.email").doesNotExist());
    }

    @Test
    void inscrire_puisSeConnecter() throws Exception {
        mvc.perform(post("/utilisateurs").contentType(MediaType.APPLICATION_JSON)
                .content(inscription("lucie", "lucie@exemple.fr"))).andExpect(status().isCreated());

        mvc.perform(post("/jetons").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"pseudo\":\"lucie\",\"motDePasse\":\"un-mot-de-passe\"}"))
                .andExpect(status().isCreated());
    }

    @Test
    void inscrire_pseudoPris_409() throws Exception {
        fabrique.utilisateur("marie");
        mvc.perform(post("/utilisateurs").contentType(MediaType.APPLICATION_JSON)
                        .content(inscription("marie", "autre@exemple.fr")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.type").value("http://localhost/documentation/erreurs/doublon"))
                .andExpect(jsonPath("$.champ").value("pseudo"));
    }

    @Test
    void inscrire_emailPrisAutreCasse_409() throws Exception {
        fabrique.utilisateur("marie");
        mvc.perform(post("/utilisateurs").contentType(MediaType.APPLICATION_JSON)
                        .content(inscription("marie2", "MARIE@exemple.fr")))
                .andExpect(status().isConflict());
    }

    @Test
    void inscrire_pseudoReserveMoi_409() throws Exception {
        mvc.perform(post("/utilisateurs").contentType(MediaType.APPLICATION_JSON)
                        .content(inscription("moi", "moi@exemple.fr")))
                .andExpect(status().isConflict());
    }

    @Test
    void inscrire_donneesInvalides_400() throws Exception {
        mvc.perform(post("/utilisateurs").contentType(MediaType.APPLICATION_JSON)
                        .content(inscription("a!", "pas-une-adresse")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void profilPublic_existant_200Hal() throws Exception {
        fabrique.utilisateur("marie");
        mvc.perform(get("/utilisateurs/marie").accept("application/hal+json"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("application/hal+json"))
                .andExpect(jsonPath("$.pseudo").value("marie"))
                .andExpect(jsonPath("$.email").doesNotExist())
                .andExpect(jsonPath("$._links.self.href").value("http://localhost/utilisateurs/marie"));
    }

    @Test
    void profilPublic_inconnu_404() throws Exception {
        mvc.perform(get("/utilisateurs/inconnu").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound());
    }
}
