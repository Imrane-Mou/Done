package fr.isima.web.dons.web.moderation;

import fr.isima.web.dons.domaine.StatutSignalement;
import jakarta.validation.constraints.NotNull;

/** Corps de {@code PATCH /signalements/{id}} : {@code {"statut": "RETENU"}} ou {@code {"statut": "REJETE"}}. */
public class DecisionSignalement {

    @NotNull
    private StatutSignalement statut;

    public StatutSignalement getStatut() {
        return statut;
    }

    public void setStatut(StatutSignalement statut) {
        this.statut = statut;
    }
}
