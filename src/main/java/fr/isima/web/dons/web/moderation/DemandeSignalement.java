package fr.isima.web.dons.web.moderation;

import fr.isima.web.dons.domaine.MotifSignalement;
import fr.isima.web.dons.domaine.Signalement;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Corps de {@code POST /annonces/{id}/signalements} et {@code POST /utilisateurs/{pseudo}/signalements}
 * (JSON ou formulaire). La description est obligatoire pour le motif {@code AUTRE} ({@code 422}).
 */
public class DemandeSignalement {

    @NotNull
    private MotifSignalement motif;

    @Size(max = Signalement.DESCRIPTION_MAX)
    private String description;

    public MotifSignalement getMotif() {
        return motif;
    }

    public void setMotif(MotifSignalement motif) {
        this.motif = motif;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }
}
