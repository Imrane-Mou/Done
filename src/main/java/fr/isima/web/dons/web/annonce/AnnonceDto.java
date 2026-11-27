package fr.isima.web.dons.web.annonce;

import com.fasterxml.jackson.annotation.JsonInclude;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.web.support.ZoneDto;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Représentation d'une annonce (jamais l'entité elle-même). */
@JsonInclude(JsonInclude.Include.NON_NULL)
@Relation(itemRelation = "annonce", collectionRelation = "annonces")
public record AnnonceDto(
        Long id,
        String titre,
        String description,
        Etat etat,
        String etatLibelle,
        ModeRemise modeRemise,
        String modeRemiseLibelle,
        StatutAnnonce statut,
        Instant datePublication,
        Instant dateModification,
        ZoneDto zone,
        Set<String> motsCles,
        String donneurPseudo,
        String donneurNomAffichage,
        Long lotId,
        /* null si l'appelant est anonyme */
        Boolean enFavori
) {

    public static AnnonceDto de(Annonce annonce, Boolean enFavori) {
        return new AnnonceDto(
                annonce.getId(),
                annonce.getTitre(),
                annonce.getDescription(),
                annonce.getEtat(),
                annonce.getEtat().getLibelle(),
                annonce.getModeRemise(),
                annonce.getModeRemise().getLibelle(),
                annonce.getStatut(),
                annonce.getDatePublication(),
                annonce.getDateModification(),
                ZoneDto.de(annonce.getZone()),
                annonce.getMotsCles().stream().map(MotCle::getLibelle)
                        .collect(Collectors.toCollection(TreeSet::new)),
                annonce.getDonneur().getPseudo(),
                annonce.getDonneur().getNomAffichage(),
                annonce.getLot() == null ? null : annonce.getLot().getId(),
                enFavori);
    }
}
