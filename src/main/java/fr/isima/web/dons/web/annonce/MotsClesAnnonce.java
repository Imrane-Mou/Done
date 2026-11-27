package fr.isima.web.dons.web.annonce;

import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.MotCle;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Sous-ressource {@code /annonces/{id}/mots-cles} : ensemble des libellés normalisés. */
public record MotsClesAnnonce(@NotNull @Size(max = Annonce.MAX_MOTS_CLES) Set<String> motsCles) {

    public static MotsClesAnnonce de(Annonce annonce) {
        return new MotsClesAnnonce(annonce.getMotsCles().stream().map(MotCle::getLibelle)
                .collect(Collectors.toCollection(TreeSet::new)));
    }
}
