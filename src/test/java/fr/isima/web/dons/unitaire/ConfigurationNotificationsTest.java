package fr.isima.web.dons.unitaire;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import fr.isima.web.dons.config.ConfigurationNotifications;
import fr.isima.web.dons.config.ProprietesApplication;
import fr.isima.web.dons.service.ExpediteurEmail;
import fr.isima.web.dons.service.ExpediteurJournal;
import fr.isima.web.dons.service.ExpediteurNotification;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/** Choix de l'expéditeur de notifications par la configuration (journal par défaut, courriel sur demande). */
class ConfigurationNotificationsTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ProprietesApplication.class)
    static class Proprietes {
    }

    private final ApplicationContextRunner contexte = new ApplicationContextRunner()
            .withUserConfiguration(Proprietes.class, ExpediteurJournal.class, ConfigurationNotifications.class)
            .withBean(JavaMailSender.class, () -> mock(JavaMailSender.class))
            // L'exécuteur des notifications asynchrones est arrêté avant elle (@DependsOn).
            .withBean("entityManagerFactory", EntityManagerFactory.class, () -> mock(EntityManagerFactory.class))
            .withPropertyValues("app.securite.cle-secrete=une-cle-de-test-tiree-au-hasard-0123456789");

    @Test
    void parDefaut_notificationsTraceesDansLeJournal() {
        contexte.run(c -> {
            assertThat(c).hasNotFailed();
            assertThat(c.getBean(ExpediteurNotification.class)).isInstanceOf(ExpediteurJournal.class);
            assertThat(c).doesNotHaveBean(ExpediteurEmail.class);
        });
    }

    /**
     * Par défaut, notifications asynchrones : un seul fil (traitement une à une, dans l'ordre
     * des validations), arrêté avant l'{@code EntityManagerFactory} dont ses tâches ont besoin.
     */
    @Test
    void parDefaut_executeurDUnSeulFil_arreteAvantLaBase() {
        contexte.run(c -> {
            assertThat(c).hasNotFailed();
            ThreadPoolTaskExecutor executeur = c.getBean(ConfigurationNotifications.EXECUTEUR, ThreadPoolTaskExecutor.class);
            assertThat(executeur.getCorePoolSize()).isEqualTo(1);
            assertThat(executeur.getMaxPoolSize()).isEqualTo(1);
            assertThat(executeur.getThreadNamePrefix()).isEqualTo("notification-");
            assertThat(c.getBeanFactory().getDependenciesForBean(ConfigurationNotifications.EXECUTEUR))
                    .contains("entityManagerFactory");
        });
    }

    @Test
    void notificationsSynchrones_aucunExecuteur() {
        contexte.withPropertyValues("app.notifications.asynchrones=false")
                .run(c -> {
                    assertThat(c).hasNotFailed();
                    assertThat(c).doesNotHaveBean(ConfigurationNotifications.EXECUTEUR);
                });
    }

    @Test
    void courrielActive_lExpediteurParCourrielPrendLaPlace() {
        contexte.withPropertyValues(
                        "app.notifications.email.actif=true",
                        "app.notifications.email.expediteur=dons@exemple.fr",
                        "app.notifications.email.url-base=https://dons.exemple.fr")
                .run(c -> {
                    assertThat(c).hasNotFailed();
                    assertThat(c.getBean(ExpediteurNotification.class)).isInstanceOf(ExpediteurEmail.class);
                });
    }

    @Test
    void courrielActiveSansUrlDeBase_demarrageRefuseAvecUnMessageClair() {
        contexte.withPropertyValues(
                        "app.notifications.email.actif=true",
                        "app.notifications.email.expediteur=dons@exemple.fr")
                .run(c -> assertThat(c).hasFailed().getFailure().rootCause()
                        .hasMessageContaining("app.notifications.email.url-base"));
    }

    @Test
    void courrielActiveSansExpediteur_demarrageRefuseAvecUnMessageClair() {
        contexte.withPropertyValues(
                        "app.notifications.email.actif=true",
                        "app.notifications.email.url-base=https://dons.exemple.fr")
                .run(c -> assertThat(c).hasFailed().getFailure().rootCause()
                        .hasMessageContaining("app.notifications.email.expediteur"));
    }
}
