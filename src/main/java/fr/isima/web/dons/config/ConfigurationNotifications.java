package fr.isima.web.dons.config;

import fr.isima.web.dons.service.ExpediteurEmail;
import fr.isima.web.dons.service.ExpediteurNotification;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.mail.javamail.JavaMailSender;

/**
 * Choix du canal de diffusion des notifications. Par défaut, {@code ExpediteurJournal}
 * (trace dans le journal). Avec {@code app.notifications.email.actif=true}, l'expéditeur
 * par courriel devient prioritaire ; il exige un serveur SMTP ({@code spring.mail.host}).
 */
@Configuration(proxyBeanMethods = false)
public class ConfigurationNotifications {

    @Bean
    @Primary
    @ConditionalOnProperty(prefix = "app.notifications.email", name = "actif", havingValue = "true")
    ExpediteurNotification expediteurEmail(JavaMailSender courrier, ProprietesApplication proprietes) {
        ProprietesApplication.Email email = proprietes.getNotifications().getEmail();
        exiger(email.getExpediteur(), "app.notifications.email.expediteur");
        exiger(email.getUrlBase(), "app.notifications.email.url-base");
        return new ExpediteurEmail(courrier, email.getExpediteur(), email.getUrlBase());
    }

    private static void exiger(String valeur, String propriete) {
        if (valeur == null || valeur.isBlank()) {
            throw new IllegalStateException("Notifications par courriel activées : "
                    + "définissez la propriété " + propriete);
        }
    }
}
