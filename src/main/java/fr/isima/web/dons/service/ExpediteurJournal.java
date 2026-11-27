package fr.isima.web.dons.service;

import fr.isima.web.dons.domaine.Notification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/** Expéditeur par défaut : trace la notification dans le journal (sortie standard). */
@Component
public class ExpediteurJournal implements ExpediteurNotification {

    private static final Logger JOURNAL = LoggerFactory.getLogger(ExpediteurJournal.class);

    @Override
    public void expedier(Notification notification) {
        JOURNAL.info("Notification {} pour {} : {}", notification.getType(),
                notification.getDestinataire().getPseudo(), notification.getId());
    }
}
