package fr.isima.web.dons.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tâche de rattrapage des notifications, <b>désactivée par défaut</b>
 * ({@code app.notifications.rattrapage.actif=false}).
 * <p>
 * À n'activer que sur <b>une seule</b> instance : plusieurs instances la
 * rejoueraient en parallèle (sans doublon grâce à la contrainte d'unicité, mais
 * inutilement). Évolution prévue : un verrou distribué (ShedLock).
 */
@Component
@EnableScheduling
@ConditionalOnProperty(prefix = "app.notifications.rattrapage", name = "actif", havingValue = "true")
public class RattrapageNotifications {

    private static final Logger JOURNAL = LoggerFactory.getLogger(RattrapageNotifications.class);

    private final ServiceNotification service;

    public RattrapageNotifications(ServiceNotification service) {
        this.service = service;
    }

    @Scheduled(fixedDelayString = "${app.notifications.rattrapage.periode}",
            initialDelayString = "${app.notifications.rattrapage.periode}")
    public void rattraper() {
        int creees = service.rattraper();
        if (creees > 0) {
            JOURNAL.info("Rattrapage : {} notification(s) créée(s)", creees);
        }
    }
}
