package fr.isima.web.dons.domaine;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.io.Serializable;
import java.util.Objects;

/** Clé composite d'un blocage : (bloqueur, bloqué). */
@Embeddable
public class BlocageId implements Serializable {

    @Column(name = "bloqueur_id")
    private Long bloqueurId;

    @Column(name = "bloque_id")
    private Long bloqueId;

    /** Réservé à JPA. */
    protected BlocageId() {
    }

    public BlocageId(Long bloqueurId, Long bloqueId) {
        this.bloqueurId = bloqueurId;
        this.bloqueId = bloqueId;
    }

    public Long getBloqueurId() {
        return bloqueurId;
    }

    public Long getBloqueId() {
        return bloqueId;
    }

    @Override
    public boolean equals(Object autre) {
        return autre instanceof BlocageId id
                && Objects.equals(bloqueurId, id.bloqueurId)
                && Objects.equals(bloqueId, id.bloqueId);
    }

    @Override
    public int hashCode() {
        return Objects.hash(bloqueurId, bloqueId);
    }
}
