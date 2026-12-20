package fr.isima.web.dons.web.annonce;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Etat;
import fr.isima.web.dons.domaine.ModeRemise;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.domaine.Photo;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.web.support.ZoneDto;
import org.springframework.hateoas.server.core.Relation;

import java.time.Instant;
import java.util.List;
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
        /* la catégorie elle-même est une ressource : lien « categorie » en HAL */
        Long categorieId,
        /*
         * pseudo du bénéficiaire quand l'annonce est réservée pour quelqu'un, montré au seul
         * donneur et au bénéficiaire lui-même ; sinon absent
         */
        String reservePour,
        /* null si l'appelant est anonyme */
        Boolean enFavori,
        /*
         * Identifiants des photos, la principale en tête : réservés aux vues HTML. Les
         * clients d'API suivent les liens « photo » (URL et type de média), sans
         * construire d'URL eux-mêmes.
         */
        @JsonIgnore List<Long> photos
) {

    /** Vue publique (cartes, listes) : le bénéficiaire d'une réservation n'y figure pas. */
    public static AnnonceDto de(Annonce annonce, Boolean enFavori) {
        return de(annonce, enFavori, null);
    }

    /**
     * @param appelantId lecteur de la représentation, {@code null} s'il est anonyme : seuls le
     *                   donneur et le bénéficiaire voient pour qui l'annonce est réservée
     */
    public static AnnonceDto de(Annonce annonce, Boolean enFavori, Long appelantId) {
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
                annonce.getCategorie().getId(),
                beneficiaireVuPar(annonce, appelantId),
                enFavori,
                annonce.getPhotos().stream().map(Photo::getId).toList());
    }

    private static String beneficiaireVuPar(Annonce annonce, Long appelantId) {
        Utilisateur beneficiaire = annonce.getReservataire();
        if (beneficiaire == null || appelantId == null) {
            return null;
        }
        return annonce.estDonneePar(appelantId) || beneficiaire.getId().equals(appelantId)
                ? beneficiaire.getPseudo() : null;
    }

    /** Photo principale, {@code null} si l'annonce n'en a pas. */
    @JsonIgnore
    public Long photoPrincipale() {
        return photos.isEmpty() ? null : photos.getFirst();
    }
}
