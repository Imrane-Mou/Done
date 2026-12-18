package fr.isima.web.dons.fonctionnel;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import fr.isima.web.dons.ApplicationDons;
import fr.isima.web.dons.FabriqueDonnees;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.service.ExpediteurNotification;
import fr.isima.web.dons.service.evenement.AnnonceReservee;
import jakarta.persistence.EntityManagerFactory;
import java.io.IOException;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.TypeExcludeFilter;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.type.classreading.MetadataReader;
import org.springframework.core.type.classreading.MetadataReaderFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Arrêt de l'application alors que des notifications attendent dans la file (diffusion
 * asynchrone) : elles sont toutes enregistrées avant la fermeture de la base.
 * <p>
 * Le test démarre et arrête sa propre application (profil {@code test}), puis relit sa base
 * H2, qui survit à la fermeture du pool de connexions ({@code DB_CLOSE_DELAY=-1}). Le contexte
 * des tests Spring ne s'y prête pas : il ne doit pas être fermé pendant un test.
 */
class ArretNotificationsTest {

    private static final int RESERVATIONS = 5;

    @Test
    void arret_notificationsEnFileEnregistreesAvantLaFermetureDeLaBase() throws Exception {
        // Les expéditions attendent le début de l'arrêt : toutes les notifications sont alors en file.
        CountDownLatch arretCommence = new CountDownLatch(1);
        ExpediteurNotification expediteurRetenu = notification -> {
            try {
                arretCommence.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        };

        String urlBase;
        try (ConfigurableApplicationContext application = new SpringApplicationBuilder(ApplicationDons.class)
                .profiles("test")
                .initializers(contexte -> {
                    contexte.getBeanFactory().registerSingleton("classesDeLApplication", new ClassesDeLApplication());
                    ((GenericApplicationContext) contexte).registerBean("expediteurRetenu",
                            ExpediteurNotification.class, () -> expediteurRetenu, bean -> bean.setPrimary(true));
                    contexte.addApplicationListener(evenement -> {
                        if (evenement instanceof ContextClosedEvent) {
                            arretCommence.countDown();
                        }
                    });
                })
                // En arguments : priment sur application-test.yml (synchrone) et application.yml (port 8080).
                .run("--app.notifications.asynchrones=true", "--server.port=0")) {
            urlBase = application.getBean(HikariDataSource.class).getJdbcUrl();
            FabriqueDonnees fabrique = new FabriqueDonnees(SharedEntityManagerCreator.createSharedEntityManager(
                    application.getBean(EntityManagerFactory.class)));
            TransactionTemplate enTransaction = new TransactionTemplate(application.getBean(PlatformTransactionManager.class));

            List<AnnonceReservee> reservations = enTransaction.execute(statut -> {
                Utilisateur marie = fabrique.utilisateur("marie");
                Utilisateur lucie = fabrique.utilisateur("lucie");
                List<AnnonceReservee> liste = new ArrayList<>();
                for (int i = 0; i < RESERVATIONS; i++) {
                    Long annonceId = fabrique.annonce(marie).statut(StatutAnnonce.PUBLIEE).enregistrer().getId();
                    liste.add(new AnnonceReservee(annonceId, lucie.getId()));
                }
                return liste;
            });
            // Une transaction validée par réservation, comme autant de requêtes.
            for (AnnonceReservee reservation : reservations) {
                enTransaction.executeWithoutResult(statut -> application.publishEvent(reservation));
            }
            assertThat(application.getBean(JdbcTemplate.class).queryForObject(
                    "select count(*) from notification", Integer.class))
                    .as("avant l'arrêt, aucune notification n'est encore enregistrée").isZero();
        }

        try (Connection connexion = DriverManager.getConnection(urlBase, "sa", "");
             Statement requete = connexion.createStatement()) {
            try (ResultSet resultat = requete.executeQuery(
                    "select count(*) from notification where type = 'ANNONCE_RESERVEE'")) {
                resultat.next();
                assertThat(resultat.getInt(1)).isEqualTo(RESERVATIONS);
            }
            requete.execute("SHUTDOWN");
        }
    }

    /**
     * Le balayage des composants ne retient que les classes de l'application, pas les
     * configurations des tests (rôle que joue, pour les tests Spring, un filtre de Spring Boot).
     */
    private static final class ClassesDeLApplication extends TypeExcludeFilter {

        private final String racine = ApplicationDons.class.getProtectionDomain().getCodeSource().getLocation().toString();

        @Override
        public boolean match(MetadataReader lecteur, MetadataReaderFactory fabrique) throws IOException {
            return !lecteur.getResource().getURL().toString().startsWith(racine);
        }
    }
}
