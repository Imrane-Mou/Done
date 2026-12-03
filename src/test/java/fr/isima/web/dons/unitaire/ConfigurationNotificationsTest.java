package fr.isima.web.dons.unitaire;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import fr.isima.web.dons.config.ConfigurationNotifications;
import fr.isima.web.dons.config.ProprietesApplication;
import fr.isima.web.dons.service.ExpediteurEmail;
import fr.isima.web.dons.service.ExpediteurJournal;
import fr.isima.web.dons.service.ExpediteurNotification;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

/** Choix de l'expéditeur de notifications par la configuration (journal par défaut, courriel sur demande). */
class ConfigurationNotificationsTest {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(ProprietesApplication.class)
    static class Proprietes {
    }

    private final ApplicationContextRunner contexte = new ApplicationContextRunner()
            .withUserConfiguration(Proprietes.class, ExpediteurJournal.class, ConfigurationNotifications.class)
            .withBean(JavaMailSender.class, () -> mock(JavaMailSender.class))
            .withPropertyValues("app.securite.cle-secrete=une-cle-de-test-tiree-au-hasard-0123456789");

    @Test
    void parDefaut_notificationsTraceesDansLeJournal() {
        contexte.run(c -> {
            assertThat(c).hasNotFailed();
            assertThat(c.getBean(ExpediteurNotification.class)).isInstanceOf(ExpediteurJournal.class);
            assertThat(c).doesNotHaveBean(ExpediteurEmail.class);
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
