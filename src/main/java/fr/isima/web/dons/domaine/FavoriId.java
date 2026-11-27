package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;

/** Clé composite d'un favori : (utilisateur, annonce). */
@Embeddable
public class FavoriId implements Serializable {

    @Column(name = "utilisateur_id")
    private Long utilisateurId;

    @Column(name = "annonce_id")
    private Long annonceId;

    /** Réservé à JPA. */
    protected FavoriId() {
    }

    public FavoriId(Long utilisateurId, Long annonceId) {
        this.utilisateurId = utilisateurId;
        this.annonceId = annonceId;
    }

    public Long getUtilisateurId() {
        return utilisateurId;
    }

    public Long getAnnonceId() {
        return annonceId;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof FavoriId id
                && Objects.equals(utilisateurId, id.utilisateurId)
                && Objects.equals(annonceId, id.annonceId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(utilisateurId, annonceId);
    }
}
