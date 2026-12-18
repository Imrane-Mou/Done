package fr.isima.web.dons.fonctionnel;

import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.matchesPattern;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.FabriqueDonnees;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

/**
 * Au bout de 5 échecs, la clé (pseudo + adresse) est refusée en 429 avec {@code Retry-After},
 * par {@code POST /jetons} comme par HTTP Basic. Le limiteur est partagé par tous les tests
 * du contexte : chaque test utilise donc ses propres pseudo et adresse.
 */
class LimitationConnexionsTest extends TestFonctionnelBase {

    private static final int MAX_ECHECS = 5;

    @BeforeEach
    void preparer() {
        fabrique.utilisateur("lea");
        fabrique.utilisateur("hugo");
    }

    private static RequestPostProcessor depuis(String adresse) {
        return requete -> {
            requete.setRemoteAddr(adresse);
            return requete;
        };
    }

    private static String identifiants(String pseudo, String motDePasse) {
        return "{\"pseudo\":\"" + pseudo + "\",\"motDePasse\":\"" + motDePasse + "\"}";
    }

    private void echecsJson(String pseudo, String adresse, int nombre) throws Exception {
        for (int i = 0; i < nombre; i++) {
            mvc.perform(post("/jetons").with(depuis(adresse)).contentType(MediaType.APPLICATION_JSON)
                            .content(identifiants(pseudo, "mauvais")))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Test
    void parLaLimite_leBonMotDePasseFonctionneEncore() throws Exception {
        echecsJson("lea", "10.0.0.1", MAX_ECHECS - 1);

        mvc.perform(post("/jetons").with(depuis("10.0.0.1")).contentType(MediaType.APPLICATION_JSON)
                        .content(identifiants("lea", FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isCreated());
    }

    @Test
    void limiteAtteinte_429AvecRetryAfterMemeAvecLeBonMotDePasse() throws Exception {
        echecsJson("lea", "10.0.0.2", MAX_ECHECS);

        mvc.perform(post("/jetons").with(depuis("10.0.0.2")).contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON).content(identifiants("lea", FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, matchesPattern("\\d+")))
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE))
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.type").value("http://localhost/documentation/erreurs/trop-de-tentatives"));
    }

    @Test
    void retryAfter_estUnNombreDeSecondesPositif() throws Exception {
        echecsJson("lea", "10.0.0.3", MAX_ECHECS);

        String secondes = mvc.perform(post("/jetons").with(depuis("10.0.0.3")).contentType(MediaType.APPLICATION_JSON)
                        .content(identifiants("lea", "mauvais")))
                .andExpect(status().isTooManyRequests())
                .andReturn().getResponse().getHeader(HttpHeaders.RETRY_AFTER);

        org.assertj.core.api.Assertions.assertThat(Integer.parseInt(secondes)).isGreaterThan(0);
    }

    @Test
    void autreAdresse_ouAutrePseudo_neSontPasBloques() throws Exception {
        echecsJson("lea", "10.0.0.4", MAX_ECHECS);

        mvc.perform(post("/jetons").with(depuis("10.0.0.5")).contentType(MediaType.APPLICATION_JSON)
                        .content(identifiants("lea", FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isCreated());
        mvc.perform(post("/jetons").with(depuis("10.0.0.4")).contentType(MediaType.APPLICATION_JSON)
                        .content(identifiants("hugo", FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isCreated());
    }

    /**
     * {@code X-Forwarded-For} n'est cru que d'un mandataire de confiance : un client qui se
     * connecte directement ne peut pas inventer une adresse à chaque essai pour échapper au
     * verrouillage (la clé du limiteur contient l'adresse).
     */
    @Test
    void clientDirect_adressesInventeesDansXForwardedFor_ignorees() throws Exception {
        for (int i = 0; i < MAX_ECHECS; i++) {
            mvc.perform(post("/jetons").with(depuis("203.0.113.7")).header("X-Forwarded-For", "198.51.100." + i)
                            .contentType(MediaType.APPLICATION_JSON).content(identifiants("lea", "mauvais")))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/jetons").with(depuis("203.0.113.7")).header("X-Forwarded-For", "198.51.100.99")
                        .contentType(MediaType.APPLICATION_JSON).content(identifiants("lea", FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isTooManyRequests());
    }

    /** Derrière le mandataire (adresse privée), l'adresse qu'il transmet distingue les clients. */
    @Test
    void derriereLeMandataire_chaqueClientASonCompteur() throws Exception {
        for (int i = 0; i < MAX_ECHECS; i++) {
            mvc.perform(post("/jetons").with(depuis("10.0.0.20")).header("X-Forwarded-For", "198.51.100.20")
                            .contentType(MediaType.APPLICATION_JSON).content(identifiants("hugo", "mauvais")))
                    .andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/jetons").with(depuis("10.0.0.20")).header("X-Forwarded-For", "198.51.100.20")
                        .contentType(MediaType.APPLICATION_JSON).content(identifiants("hugo", FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isTooManyRequests());
        mvc.perform(post("/jetons").with(depuis("10.0.0.20")).header("X-Forwarded-For", "198.51.100.21")
                        .contentType(MediaType.APPLICATION_JSON).content(identifiants("hugo", FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isCreated());
    }

    @Test
    void connexionReussie_remetLeCompteurAZero() throws Exception {
        echecsJson("lea", "10.0.0.6", MAX_ECHECS - 1);
        mvc.perform(post("/jetons").with(depuis("10.0.0.6")).contentType(MediaType.APPLICATION_JSON)
                        .content(identifiants("lea", FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isCreated());

        echecsJson("lea", "10.0.0.6", MAX_ECHECS - 1);
        mvc.perform(post("/jetons").with(depuis("10.0.0.6")).contentType(MediaType.APPLICATION_JSON)
                        .content(identifiants("lea", FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isCreated());
    }

    @Test
    void pseudoInconnu_estCompteLuiAussi() throws Exception {
        echecsJson("fantome", "10.0.0.7", MAX_ECHECS);

        mvc.perform(post("/jetons").with(depuis("10.0.0.7")).contentType(MediaType.APPLICATION_JSON)
                        .content(identifiants("fantome", "mauvais")))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void formulaireNavigateur_303VersConnexionAvecLeMotifTropDeTentatives() throws Exception {
        echecsJson("lea", "10.0.0.8", MAX_ECHECS);

        mvc.perform(post("/jetons").with(depuis("10.0.0.8")).with(Csrf.jeton()).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("pseudo", "lea").param("motDePasse", FabriqueDonnees.MOT_DE_PASSE)
                        .param("retour", "/annonces"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION,
                        "http://localhost/connexion?erreur=trop-de-tentatives&retour=%2Fannonces"))
                .andExpect(header().doesNotExist(HttpHeaders.SET_COOKIE));
    }

    @Test
    void httpBasic_memeLimiteQueLesJetons() throws Exception {
        for (int i = 0; i < MAX_ECHECS; i++) {
            mvc.perform(get("/moi").with(depuis("10.0.0.9")).accept(MediaType.APPLICATION_JSON)
                            .with(httpBasic("lea", "mauvais")))
                    .andExpect(status().isUnauthorized());
        }

        mvc.perform(get("/moi").with(depuis("10.0.0.9")).accept(MediaType.APPLICATION_JSON)
                        .with(httpBasic("lea", FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string(HttpHeaders.RETRY_AFTER, matchesPattern("\\d+")))
                .andExpect(jsonPath("$.type").value("http://localhost/documentation/erreurs/trop-de-tentatives"));
    }

    @Test
    void echecsParJetonsEtParBasic_secumulent() throws Exception {
        echecsJson("lea", "10.0.0.10", MAX_ECHECS - 1);
        mvc.perform(get("/moi").with(depuis("10.0.0.10")).accept(MediaType.APPLICATION_JSON)
                        .with(httpBasic("lea", "mauvais")))
                .andExpect(status().isUnauthorized());

        mvc.perform(post("/jetons").with(depuis("10.0.0.10")).contentType(MediaType.APPLICATION_JSON)
                        .content(identifiants("lea", FabriqueDonnees.MOT_DE_PASSE)))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void pageDeConnexion_afficheLeMessageTropDeTentatives() throws Exception {
        mvc.perform(get("/connexion").queryParam("erreur", "trop-de-tentatives").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(org.hamcrest.Matchers.containsString("Trop de tentatives")));
    }
}
