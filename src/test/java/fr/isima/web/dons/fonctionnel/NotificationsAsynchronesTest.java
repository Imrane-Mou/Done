package fr.isima.web.dons.fonctionnel;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import fr.isima.web.dons.config.ConfigurationNotifications;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.service.ExpediteurNotification;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.TestPropertySource;

/**
 * Notifications asynchrones, comme hors du profil {@code test} (qui les rend synchrones).
 * L'expéditeur est remplacé par un expéditeur qui reste bloqué tant que le test ne le libère
 * pas, comme un serveur SMTP muet : la requête doit répondre sans l'attendre, et la
 * notification être enregistrée une fois l'expéditeur libéré.
 */
@TestPropertySource(properties = "app.notifications.asynchrones=true")
class NotificationsAsynchronesTest extends TestFonctionnelSansTransaction {

    private static final String HAL = "application/hal+json";

    /** Libère l'expéditeur ; renouvelé à chaque test. */
    private static volatile CountDownLatch liberation = new CountDownLatch(1);
    private static final AtomicReference<String> filExpediteur = new AtomicReference<>();
    private static final AtomicBoolean expeditionTerminee = new AtomicBoolean();

    @TestConfiguration
    static class ExpediteurBloquant {

        @Bean
        @Primary
        ExpediteurNotification expediteurBloquant() {
            return notification -> {
                filExpediteur.set(Thread.currentThread().getName());
                try {
                    liberation.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                expeditionTerminee.set(true);
            };
        }
    }

    @Autowired
    private ApplicationContext contexte;

    private String url;

    @BeforeEach
    void preparer() {
        liberation = new CountDownLatch(1);
        filExpediteur.set(null);
        expeditionTerminee.set(false);
        url = enTransaction(() -> {
            Utilisateur marie = fabrique.utilisateur("marie");
            fabrique.utilisateur("lucie");
            return "/annonces/" + fabrique.annonce(marie).statut(StatutAnnonce.PUBLIEE).enregistrer().getId();
        });
    }

    @Test
    void reservation_repondSansAttendreLExpediteur_notificationDiffuseeParUnFilDedie() throws Exception {
        try {
            mvc.perform(patch(url).header(HttpHeaders.AUTHORIZATION, bearer("marie"))
                            .header(HttpHeaders.IF_MATCH, etag(url, "marie"))
                            .contentType("application/merge-patch+json").accept(HAL)
                            .content("{\"statut\":\"RESERVEE\",\"reservePour\":\"lucie\"}"))
                    .andExpect(status().isOk());

            assertThat(expeditionTerminee).as("la réponse n'a pas attendu l'expéditeur").isFalse();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                    assertThat(filExpediteur.get()).as("fil de l'expéditeur").startsWith("notification-"));
        } finally {
            liberation.countDown();
        }

        await().atMost(Duration.ofSeconds(5)).untilAsserted(() ->
                assertThat(typesDesNotifications("lucie")).containsExactly("ANNONCE_RESERVEE"));
        assertThat(typesDesNotifications("marie")).as("le donneur n'est pas notifié").isEmpty();
    }

    /** L'exécuteur des notifications s'ajoute à celui de Spring Boot sans le remplacer. */
    @Test
    void executeurDeSpringBoot_conserve() {
        assertThat(contexte.containsBean(ConfigurationNotifications.EXECUTEUR)).isTrue();
        assertThat(contexte.containsBean("applicationTaskExecutor")).isTrue();
    }

    private List<String> typesDesNotifications(String pseudo) throws Exception {
        String corps = mvc.perform(get("/moi/notifications").accept(HAL)
                        .header(HttpHeaders.AUTHORIZATION, bearer(pseudo)))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(corps, "$.._embedded.notifications[*].type");
    }
}
