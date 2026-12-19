package fr.isima.web.dons.web.avis;

import fr.isima.web.dons.domaine.Avis;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Corps de {@code POST /annonces/{id}/avis} (JSON ou formulaire). */
public class DemandeAvis {

    @NotNull
    @Min(Avis.NOTE_MIN)
    @Max(Avis.NOTE_MAX)
    private Integer note;

    @Size(max = Avis.COMMENTAIRE_MAX)
    private String commentaire;

    public Integer getNote() {
        return note;
    }

    public void setNote(Integer note) {
        this.note = note;
    }

    public String getCommentaire() {
        return commentaire;
    }

    public void setCommentaire(String commentaire) {
        this.commentaire = commentaire;
    }
}
