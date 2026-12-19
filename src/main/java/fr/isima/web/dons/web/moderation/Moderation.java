package fr.isima.web.dons.web.moderation;

import fr.isima.web.dons.domaine.MotifSignalement;
import org.springframework.stereotype.Component;

/** Référentiel des gabarits ({@code ${@moderation.motifs()}}) : motifs proposés par les formulaires de signalement. */
@Component("moderation")
public class Moderation {

    public MotifSignalement[] motifs() {
        return MotifSignalement.values();
    }
}
