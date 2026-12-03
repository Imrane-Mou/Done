package fr.isima.web.dons.unitaire;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import fr.isima.web.dons.client.Annonce;
import fr.isima.web.dons.client.ClientDons;
import fr.isima.web.dons.client.ErreurApi;
import fr.isima.web.dons.client.Jeton;
import java.net.URI;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Publication : le serveur décrit lui-même l'écriture possible (modèle HAL-FORMS : adresse,
 * champs obligatoires, valeurs permises). Le client s'y conforme sans rien connaître d'avance.
 */
class ClientDonsPublicationTest {

    private static final String HAL = "application/hal+json";

    private static final String RACINE = """
            {"_links":{"self":{"href":"%URL%/"},"annonces":{"href":"%URL%/api/objets"}}}
            """;

    private static final String COLLECTION_AVEC_MODELE = """
            {"_links":{"self":{"href":"%URL%/api/objets"}},
             "_templates":{"default":{"method":"POST","contentType":"application/json",
               "target":"%URL%/api/objets/nouveau",
               "properties":[
                 {"name":"titre","required":true,"minLength":5},
                 {"name":"description","required":true,"minLength":10},
                 {"name":"etat","required":true,"options":{"inline":["NEUF","BON_ETAT","A_REPARER"]}},
                 {"name":"codePostal","required":true},
                 {"name":"ville","required":true},
                 {"name":"modeRemise","required":true,"options":{"inline":["MAIN_PROPRE","ENVOI"]}},
                 {"name":"motsCles"},
                 {"name":"statut","options":{"inline":["BROUILLON","PUBLIEE"]}}]}}}
            """;

    private static final String COLLECTION_SANS_MODELE = """
            {"_links":{"self":{"href":"%URL%/api/objets"}}}
            """;

    private static final String ANNONCE_CREEE = """
            {"id":99,"titre":"Lampe de chevet","etat":"BON_ETAT","statut":"PUBLIEE",
             "zone":{"codePostal":"63000","ville":"Clermont-Ferrand"},
             "motsCles":["luminaire"],"donneurPseudo":"marie"}
            """;

    private ServeurFactice serveur;
    private ClientDons client;

    @BeforeEach
    void preparer() {
        serveur = new ServeurFactice().sur("GET", "/", 200, HAL, RACINE);
        client = new ClientDons(URI.create(serveur.url() + "/"));
        client.utiliserJeton(new Jeton("abc.def", Instant.parse("2026-12-03T16:31:19Z")));
    }

    @AfterEach
    void arreter() {
        serveur.close();
    }

    private static Map<String, Object> champsValides() {
        Map<String, Object> champs = new LinkedHashMap<>();
        champs.put("titre", "Lampe de chevet");
        champs.put("description", "Lampe en laiton, abat-jour en lin");
        champs.put("etat", "BON_ETAT");
        champs.put("codePostal", "63000");
        champs.put("ville", "Clermont-Ferrand");
        champs.put("modeRemise", "MAIN_PROPRE");
        champs.put("motsCles", List.of("luminaire"));
        champs.put("statut", "PUBLIEE");
        return champs;
    }

    private long nombreDePosts() {
        return serveur.requetes().stream().filter(r -> r.methode().equals("POST")).count();
    }

    @Test
    void publier_posteSurLaCibleDuModeleEtRetourneLAnnonceCreee() {
        serveur.sur("GET", "/api/objets", 200, HAL, COLLECTION_AVEC_MODELE)
                .sur("POST", "/api/objets/nouveau", 201, HAL, ANNONCE_CREEE);

        Annonce annonce = client.publier(champsValides());

        assertThat(annonce.id()).isEqualTo(99L);
        assertThat(annonce.titre()).isEqualTo("Lampe de chevet");
        ServeurFactice.Requete envoyee = serveur.derniere();
        assertThat(envoyee.methode()).isEqualTo("POST");
        assertThat(envoyee.chemin()).isEqualTo("/api/objets/nouveau");
        assertThat(envoyee.entetes().get("authorization")).isEqualTo("Bearer abc.def");
        assertThat(envoyee.entetes().get("content-type")).startsWith("application/json");
        assertThat(envoyee.corps()).contains("\"titre\":\"Lampe de chevet\"")
                .contains("\"motsCles\":[\"luminaire\"]").contains("\"statut\":\"PUBLIEE\"");
    }

    @Test
    void champObligatoireManquant_erreurAvantToutEnvoi() {
        serveur.sur("GET", "/api/objets", 200, HAL, COLLECTION_AVEC_MODELE);
        Map<String, Object> champs = champsValides();
        champs.remove("titre");
        champs.put("ville", "  ");

        assertThatThrownBy(() -> client.publier(champs))
                .isInstanceOf(ErreurApi.class)
                .hasMessageContaining("titre")
                .hasMessageContaining("ville");
        assertThat(nombreDePosts()).isZero();
    }

    @Test
    void valeurHorsDesOptionsDuModele_erreurQuiListeLesValeursPermises() {
        serveur.sur("GET", "/api/objets", 200, HAL, COLLECTION_AVEC_MODELE);
        Map<String, Object> champs = champsValides();
        champs.put("etat", "CASSE");

        assertThatThrownBy(() -> client.publier(champs))
                .isInstanceOf(ErreurApi.class)
                .hasMessageContaining("etat")
                .hasMessageContaining("CASSE")
                .hasMessageContaining("A_REPARER");
        assertThat(nombreDePosts()).isZero();
    }

    @Test
    void serveurSansModeleDeCreation_inviteASeConnecter() {
        serveur.sur("GET", "/api/objets", 200, HAL, COLLECTION_SANS_MODELE);

        assertThatThrownBy(() -> client.publier(champsValides()))
                .isInstanceOf(ErreurApi.class)
                .hasMessageContaining("connect");
        assertThat(nombreDePosts()).isZero();
    }

    @Test
    void refusDuServeur_detailDuProblemeRepris() {
        serveur.sur("GET", "/api/objets", 200, HAL, COLLECTION_AVEC_MODELE)
                .sur("POST", "/api/objets/nouveau", 422, "application/problem+json",
                        "{\"title\":\"Règle métier\",\"detail\":\"Trop de mots-clés\"}");

        assertThatThrownBy(() -> client.publier(champsValides()))
                .isInstanceOfSatisfying(ErreurApi.class, e -> {
                    assertThat(e.statut()).isEqualTo(422);
                    assertThat(e.getMessage()).contains("Trop de mots-clés");
                });
    }
}
