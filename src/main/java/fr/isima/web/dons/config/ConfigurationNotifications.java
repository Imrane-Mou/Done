package fr.isima.web.dons.config;

import fr.isima.web.dons.service.ExpediteurEmail;
import fr.isima.web.dons.service.ExpediteurNotification;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.context.annotation.Primary;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Choix du canal de diffusion des notifications. Par défaut, {@code ExpediteurJournal}
 * (trace dans le journal). Avec {@code app.notifications.email.actif=true}, l'expéditeur
 * par courriel devient prioritaire ; il exige un serveur SMTP ({@code spring.mail.host}).
 */
@Configuration(proxyBeanMethods = false)
public class ConfigurationNotifications {

    /** Nom de l'exécuteur des écouteurs {@code @Async} de {@code ServiceNotification}. */
    public static final String EXECUTEUR = "executeurNotifications";

    /**
     * Notifications enregistrées et diffusées hors du fil de la requête, une fois sa
     * transaction validée : la requête répond sans les attendre, ni attendre l'envoi des
     * courriels (un serveur SMTP lent ne la retarde plus). {@code app.notifications.asynchrones=false} :
     * diffusion dans le fil de la requête, comme le supposent les tests qui lisent ses effets aussitôt.
     * <p>
     * <b>Un seul fil</b> : les notifications sont traitées une à une, dans l'ordre des
     * validations, avec une seule connexion à la base. La règle « au plus une notification
     * non lue par conversation » n'en dépend pas : la contrainte d'unicité de la migration V7
     * la garantit aussi entre deux instances, et la notification refusée est abandonnée sans
     * erreur ({@code ServiceNotification#surMessageEnvoye}).
     * <p>
     * À l'arrêt, la file est vidée (30 s au plus) <b>avant</b> la fermeture de
     * l'{@code EntityManagerFactory} et de la source de données dont les tâches ont besoin
     * ({@code @DependsOn} : un bean est détruit avant ceux dont il dépend). Au-delà, ou en cas
     * d'arrêt brutal, les notifications en file sont perdues (le rattrapage, s'il est activé,
     * rejoue celles des recherches sauvegardées).
     * <p>
     * Ce bean étant un {@code Executor}, Spring Boot renoncerait au sien
     * ({@code applicationTaskExecutor}) : {@code spring.task.execution.mode=force} le conserve.
     */
    @Configuration(proxyBeanMethods = false)
    @EnableAsync
    @ConditionalOnProperty(prefix = "app.notifications", name = "asynchrones", havingValue = "true",
            matchIfMissing = true)
    static class Asynchrones {

        @Bean(name = EXECUTEUR)
        @DependsOn("entityManagerFactory")
        ThreadPoolTaskExecutor executeurNotifications() {
            ThreadPoolTaskExecutor executeur = new ThreadPoolTaskExecutor();
            executeur.setCorePoolSize(1);
            executeur.setMaxPoolSize(1);
            executeur.setThreadNamePrefix("notification-");
            executeur.setWaitForTasksToCompleteOnShutdown(true);
            executeur.setAwaitTerminationSeconds(30);
            return executeur;
        }
    }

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
