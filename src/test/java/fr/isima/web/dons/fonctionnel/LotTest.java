package fr.isima.web.dons.fonctionnel;

import com.jayway.jsonpath.JsonPath;
import fr.isima.web.dons.Csrf;
import fr.isima.web.dons.depot.DepotAnnonce;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Lots : création, sous-collection, invariant, transaction groupée, validateurs, HTML. */
class LotTest extends TestFonctionnelBase {

    private static final String HAL = "application/hal+json";

    @Autowired
    private DepotAnnonce depotAnnonce;

    private Annonce casseroles;
    private Annonce robot;
    private Annonce perceuseDePaul;

    @BeforeEach
    void preparer() {
        Utilisateur marie = fabrique.utilisateur("marie");
        Utilisateur paul = fabrique.utilisateur("paul");
        casseroles = fabrique.annonce(marie).titre("Lot de casseroles").motsCles("cuisine").enregistrer();
        robot = fabrique.annonce(marie).titre("Robot pâtissier").motsCles("cuisine").enregistrer();
        perceuseDePaul = fabrique.annonce(paul).titre("Perceuse sans fil").enregistrer();
        fabrique.synchroniser();
    }

    private String creerLot() throws Exception {
        String location = mvc.perform(post("/lots").header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .content("{\"titre\":\"Équipement de cuisine\",\"annonces\":[" + casseroles.getId() + "]}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nombreAnnonces").value(1))
                .andExpect(jsonPath("$._embedded.annonces[0].titre").value("Lot de casseroles"))
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        return location.replace("http://localhost", "");
    }

    @Test
    void creer_puisConsulter_annoncesEmbarqueesEtLiens() throws Exception {
        String url = creerLot();

        mvc.perform(get(url).accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Équipement de cuisine"))
                .andExpect(jsonPath("$.statut").value("OUVERT"))
                .andExpect(jsonPath("$._embedded.annonces", hasSize(1)))
                .andExpect(jsonPath("$._links.annonces.href").value("http://localhost" + url + "/annonces"))
                .andExpect(jsonPath("$._links.donneur.href").value("http://localhost/utilisateurs/marie"));
        mvc.perform(get("/annonces/" + casseroles.getId()).accept(HAL))
                .andExpect(jsonPath("$._links.lot.href").value("http://localhost" + url));
    }

    @Test
    void creer_avecLAnnonceDUnAutreDonneur_422SansEffet() throws Exception {
        mvc.perform(post("/lots").header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .content("{\"titre\":\"Lot mélangé\",\"annonces\":[" + perceuseDePaul.getId() + "]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.type").value("http://localhost/documentation/erreurs/regle-metier"))
                .andExpect(jsonPath("$.detail").value("Une annonce ne peut être rattachée qu'à un lot de son propre donneur"));
        assertThat(depotAnnonce.findById(perceuseDePaul.getId()).orElseThrow().getLot()).isNull();
    }

    @Test
    void rattacher_annonceDUnAutreDonneur_422() throws Exception {
        String url = creerLot();
        mvc.perform(put(url + "/annonces/" + perceuseDePaul.getId()).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void sousCollection_rattacherDetacher_idempotentsEtEtagDuLotMisAJour() throws Exception {
        String url = creerLot();
        String etagAvant = mvc.perform(get(url).accept(HAL)).andReturn().getResponse().getHeader(HttpHeaders.ETAG);

        mvc.perform(put(url + "/annonces/" + robot.getId()).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent());
        mvc.perform(put(url + "/annonces/" + robot.getId()).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent());

        // La composition a changé : l'ancien ETag ne vaut plus, même si la version du lot est inchangée.
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.IF_NONE_MATCH, etagAvant))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nombreAnnonces").value(2));
        mvc.perform(get(url + "/annonces").accept(HAL))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.annonces[*].titre", containsInAnyOrder("Lot de casseroles", "Robot pâtissier")))
                .andExpect(jsonPath("$._links.lot.href").value("http://localhost" + url));

        mvc.perform(delete(url + "/annonces/" + casseroles.getId()).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent());
        mvc.perform(get(url).accept(HAL)).andExpect(jsonPath("$.nombreAnnonces").value(1));
    }

    @Test
    void reserverLeLot_transactionGroupee() throws Exception {
        String url = creerLot();
        mvc.perform(put(url + "/annonces/" + robot.getId()).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isNoContent());
        String etag = etag(url, "marie");

        mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie")).header(HttpHeaders.IF_MATCH, etag)
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content("{\"statut\":\"RESERVE\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RESERVE"))
                .andExpect(jsonPath("$._embedded.annonces[*].statut", containsInAnyOrder("RESERVEE", "RESERVEE")));
        assertThat(depotAnnonce.findById(robot.getId()).orElseThrow().getStatut()).isEqualTo(StatutAnnonce.RESERVEE);
    }

    @Test
    void ecrituresDuLot_conditionnellesEtReserveesAuDonneur() throws Exception {
        String url = creerLot();

        mvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"titre\":\"Cuisine complète\"}"))
                .andExpect(status().isPreconditionRequired());
        mvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, bearer("paul")).header(HttpHeaders.IF_MATCH, "*")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"titre\":\"Cuisine complète\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(put(url + "/annonces/" + perceuseDePaul.getId()).header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(status().isForbidden());
        mvc.perform(put(url).header(HttpHeaders.AUTHORIZATION, bearer("marie")).header(HttpHeaders.IF_MATCH, etag(url, "marie"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL).content("{\"titre\":\"Cuisine complète\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Cuisine complète"));
    }

    /**
     * {@code DELETE} retire le lot, comme une annonce : il n'existe plus que pour son donneur,
     * ses annonces redeviennent libres, et les conversations des demandeurs à son sujet, avec
     * leurs messages, sont conservées. Idempotent.
     */
    @Test
    void delete_retireLeLot_annoncesLibereesConversationsConservees() throws Exception {
        String url = creerLot();
        String conversation = mvc.perform(post("/conversations").header(HttpHeaders.AUTHORIZATION, bearer("paul"))
                        .contentType(MediaType.APPLICATION_JSON).accept(HAL)
                        .content("{\"lotId\":" + url.substring(url.lastIndexOf('/') + 1) + "}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION).replace("http://localhost", "");
        mvc.perform(post(conversation + "/messages").header(HttpHeaders.AUTHORIZATION, bearer("paul"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"contenu\":\"Toujours disponible ?\"}"))
                .andExpect(status().isCreated());

        mvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, bearer("marie")).header(HttpHeaders.IF_MATCH, etag(url, "marie")))
                .andExpect(status().isNoContent());
        fabrique.synchroniser();

        mvc.perform(get(url).accept(HAL)).andExpect(status().isNotFound());
        mvc.perform(get(url).accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut").value("RETIRE"))
                .andExpect(jsonPath("$.nombreAnnonces").value(0));
        assertThat(depotAnnonce.findById(casseroles.getId()).orElseThrow().getLot()).isNull();
        mvc.perform(get(conversation + "/messages").accept(HAL).header(HttpHeaders.AUTHORIZATION, bearer("paul")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$._embedded.messages[0].contenu").value("Toujours disponible ?"));

        mvc.perform(delete(url).header(HttpHeaders.AUTHORIZATION, bearer("marie")).header(HttpHeaders.IF_MATCH, etag(url, "marie")))
                .andExpect(status().isNoContent());
    }

    /** Un seul bouton de retrait (le statut RETIRE n'est pas proposé une seconde fois). */
    @Test
    void html_retirerLeLot_unSeulBoutonPuis303() throws Exception {
        String url = creerLot();
        Cookie cookie = new Cookie("jeton", jetonPour("marie"));

        String page = mvc.perform(get(url).accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(page).doesNotContain("Supprimer le lot");
        assertThat(page.split("Retirer le lot", -1)).as("occurrences de « Retirer le lot »").hasSize(2);

        mvc.perform(post(url).with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("_method", "DELETE").param("_etag", etag(url, "marie")))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, "/lots?donneur=moi&message=lot-retire"));
        mvc.perform(get("/lots").queryParam("donneur", "moi").queryParam("message", "lot-retire")
                        .accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(content().string(containsString("conversations à son sujet sont conservées")));
    }

    @Test
    void collection_filtreDonneurEtLotsDeMoi() throws Exception {
        creerLot();
        String reponse = mvc.perform(get("/lots").accept(HAL).queryParam("donneur", "marie"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertThat(JsonPath.<Integer>read(reponse, "$.page.totalElements")).isEqualTo(1);
        mvc.perform(get("/lots").accept(HAL).queryParam("donneur", "paul"))
                .andExpect(jsonPath("$._embedded.lots").isEmpty());
        mvc.perform(get("/lots").accept(HAL).queryParam("donneur", "moi").header(HttpHeaders.AUTHORIZATION, bearer("marie")))
                .andExpect(jsonPath("$._embedded.lots[0].nombreAnnonces").value(1));
    }

    @Test
    void html_detailEtGestionParFormulaires() throws Exception {
        String url = creerLot();
        Cookie cookie = new Cookie("jeton", jetonPour("marie"));

        mvc.perform(get(url).accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Équipement de cuisine"), containsString("Lot de casseroles"),
                        containsString("Ajouter au lot"), containsString("Robot pâtissier"))));

        mvc.perform(post(url + "/annonces/" + robot.getId()).with(Csrf.jeton()).cookie(cookie).accept(MediaType.TEXT_HTML)
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).param("_method", "PUT"))
                .andExpect(status().isSeeOther())
                .andExpect(header().string(HttpHeaders.LOCATION, url + "?message=annonce-ajoutee"));

        mvc.perform(get("/lots").accept(MediaType.TEXT_HTML))
                .andExpect(status().isOk())
                .andExpect(content().string(allOf(containsString("Équipement de cuisine"), containsString("2 objets"))));
        mvc.perform(get("/lots/nouveau").accept(MediaType.TEXT_HTML).cookie(cookie))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Constituer un lot")));
    }

    @Test
    void html_creerLotParFormulaire() throws Exception {
        String location = mvc.perform(post("/lots").with(Csrf.jeton()).cookie(new Cookie("jeton", jetonPour("marie")))
                        .accept(MediaType.TEXT_HTML).contentType(MediaType.APPLICATION_FORM_URLENCODED)
                        .param("titre", "Tout pour la cuisine")
                        .param("annonces", String.valueOf(casseroles.getId()), String.valueOf(robot.getId())))
                .andExpect(status().isSeeOther())
                .andReturn().getResponse().getHeader(HttpHeaders.LOCATION);
        assertThat(location).matches("/lots/\\d+\\?message=lot-cree");
        assertThat(depotAnnonce.findById(robot.getId()).orElseThrow().getLot()).isNotNull();
    }
}
