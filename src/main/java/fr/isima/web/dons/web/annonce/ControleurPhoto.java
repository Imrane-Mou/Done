package fr.isima.web.dons.web.annonce;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.depot.VersionAnnonce;
import fr.isima.web.dons.depot.VersionPhoto;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Photo;
import fr.isima.web.dons.securite.Appelant;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.PhotoTropVolumineuseException;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.Pagination;
import fr.isima.web.dons.web.support.Redirections;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.hateoas.CollectionModel;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.Link;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.ModelAndView;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.List;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.afford;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/**
 * Photos d'une annonce : sous-ressource {@code /annonces/{id}/photos}.
 * <ul>
 *   <li>{@code GET /annonces/{id}/photos} : métadonnées (HAL), chaque élément ayant
 *       pour {@code self} l'image elle-même ;</li>
 *   <li>{@code GET /annonces/{id}/photos/{photoId}} : l'image ({@code image/jpeg},
 *       {@code image/png} ou {@code image/webp}). Une photo étant immuable, l'ETag
 *       ne change jamais et la réponse est cacheable longtemps ({@code immutable}) ;
 *       {@code 304} sans lire les octets ;</li>
 *   <li>{@code POST /annonces/{id}/photos} : ajout, corps brut ({@code Content-Type:
 *       image/…}) pour l'API, {@code multipart/form-data} pour le formulaire HTML ;</li>
 *   <li>{@code DELETE /annonces/{id}/photos/{photoId}} : retrait idempotent.</li>
 * </ul>
 * Ajouter une photo ne peut écraser aucune donnée : {@code If-Match} y est facultatif
 * (vérifié s'il est présent). Les octets sont en base, jamais sur le disque de
 * l'instance : n'importe quelle instance sert n'importe quelle photo.
 */
@Controller
@RequestMapping("/annonces/{id}/photos")
public class ControleurPhoto {

    static final String TYPE = "photo";
    static final String WEBP = "image/webp";

    private final ServiceAnnonce service;

    public ControleurPhoto(ServiceAnnonce service) {
        this.service = service;
    }

    // ------------------------------------------------------------ collection

    @GetMapping(produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<CollectionModel<?>> listerHal(@PathVariable Long id,
                                                        @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                        ServletWebRequest requete) {
        Long appelant = Appelant.id(moi);
        MediaType media = TypesMedias.choisir(requete.getRequest(), ControleurAnnonce.PRODUITS_HAL);
        CacheControl cache = ConfigurationCache.pourLecturePublique(moi != null);
        VersionAnnonce version = service.versionConsultable(id, appelant);
        if (Conditionnel.nonModifie(requete, etagCollection(id, version.version(), version.donneurId(), media, appelant),
                version.dateModification(), cache)) {
            return null;
        }
        Annonce annonce = service.consulter(id, appelant);
        Conditionnel.actualiser(requete,
                etagCollection(id, annonce.getVersion(), annonce.getDonneur().getId(), media, appelant),
                annonce.getDateModification());
        return ResponseEntity.ok().cacheControl(cache).body(modeleCollection(annonce, appelant));
    }

    /** Ajout par l'API : le corps est l'image elle-même. {@code 201} + {@code Location} de l'image. */
    @PostMapping(consumes = {MediaType.IMAGE_JPEG_VALUE, MediaType.IMAGE_PNG_VALUE, WEBP},
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<PhotoDto>> ajouter(@PathVariable Long id,
                                                         @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                         HttpServletRequest requete) {
        byte[] octets;
        try {
            octets = lireBorne(requete.getInputStream(), requete.getContentLengthLong());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Photo photo = service.ajouterPhoto(id, moi.getId(),
                Conditionnel.versionAttendueFacultative(requete, ControleurAnnonce.TYPE, id), octets);
        EntityModel<PhotoDto> modele = modelePhoto(id, photo, true);
        return Conditionnel.validateurs(ResponseEntity.created(lienImage(id, photo).toUri()), etag(photo.getId(),
                        photo.getVersion(), photo.getFormat().getExtension()), photo.getDateAjout())
                .body(modele);
    }

    // ------------------------------------------------------------------ image

    /**
     * Une seule représentation, l'image : un client qui n'accepte que du JSON reçoit
     * {@code 406}. (Pas de {@code produces} : sans {@code Accept}, la négociation
     * globale suppose du HTML, alors qu'ici tout client accepte l'image.)
     */
    @GetMapping("/{photoId}")
    public ResponseEntity<byte[]> image(@PathVariable Long id, @PathVariable Long photoId,
                                        @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                        ServletWebRequest requete) {
        VersionPhoto version = service.versionPhoto(id, photoId, Appelant.id(moi));
        MediaType type = MediaType.parseMediaType(version.format().getTypeMedia());
        if (!TypesMedias.accepte(requete.getRequest(), type)) {
            throw new ResponseStatusException(HttpStatus.NOT_ACCEPTABLE,
                    "Cette photo n'existe qu'en " + type + " : ajoutez ce type (ou image/*) à l'en-tête Accept.");
        }
        // Octets identiques pour tous : cache partagé autorisé dès que l'annonce est publique.
        CacheControl cache = version.estPublique() ? ConfigurationCache.PUBLIC_TRES_LONG : ConfigurationCache.PRIVE;
        String extension = version.format().getExtension();
        if (Conditionnel.nonModifie(requete, etag(photoId, version.version(), extension), version.dateAjout(), cache)) {
            return null;
        }
        byte[] octets = service.contenuPhoto(version);
        return ResponseEntity.ok()
                .contentType(type)
                .contentLength(octets.length)
                .cacheControl(cache)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename("photo-" + photoId + "." + extension).build().toString())
                .body(octets);
    }

    /** Retrait idempotent ({@code 204}, même si la photo n'existe plus). */
    @DeleteMapping("/{photoId}")
    public ResponseEntity<Void> retirer(@PathVariable Long id, @PathVariable Long photoId,
                                        @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        service.retirerPhoto(id, moi.getId(), photoId);
        return ResponseEntity.noContent().build();
    }

    // ===================================================== formulaires HTML

    /**
     * Formulaire {@code multipart/form-data} de la page de l'annonce, puis
     * {@code 303} vers cette page. Taille bornée en amont par
     * {@code spring.servlet.multipart.max-file-size} ({@code 413}).
     */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ModelAndView ajouterDepuisFormulaire(@PathVariable Long id, @RequestParam("photo") MultipartFile fichier,
                                                @AuthenticationPrincipal UtilisateurAuthentifie moi,
                                                HttpServletRequest requete) throws IOException {
        if (fichier.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez une photo à envoyer.");
        }
        try (InputStream flux = fichier.getInputStream()) {
            service.ajouterPhoto(id, moi.getId(),
                    Conditionnel.versionAttendueFacultative(requete, ControleurAnnonce.TYPE, id),
                    lireBorne(flux, fichier.getSize()));
        }
        return Redirections.voirAutre("/annonces/{id}?message=photo-ajoutee", id);
    }

    /** {@code _method=DELETE} depuis la page de l'annonce. */
    @DeleteMapping(value = "/{photoId}", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView retirerDepuisFormulaire(@PathVariable Long id, @PathVariable Long photoId,
                                                @AuthenticationPrincipal UtilisateurAuthentifie moi) {
        service.retirerPhoto(id, moi.getId(), photoId);
        return Redirections.voirAutre("/annonces/{id}?message=photo-retiree", id);
    }

    // ---------------------------------------------------------- liens (partagés)

    /** Lien vers l'image d'une photo, typé ({@code type: image/jpeg…}). */
    public static Link lienImage(Long annonceId, Photo photo) {
        return linkTo(methodOn(ControleurPhoto.class).image(annonceId, photo.getId(), null, null)).withSelfRel()
                .withType(photo.getFormat().getTypeMedia());
    }

    public static Link lienCollection(Long annonceId) {
        return linkTo(methodOn(ControleurPhoto.class).listerHal(annonceId, null, null)).withRel("photos");
    }

    // ---------------------------------------------------------------- interne

    /**
     * Lit au plus {@link Photo#TAILLE_MAX} octets : un corps plus gros est refusé
     * ({@code 413}) sans être chargé en mémoire.
     */
    static byte[] lireBorne(InputStream flux, long longueurAnnoncee) throws IOException {
        if (longueurAnnoncee > Photo.TAILLE_MAX) {
            throw new PhotoTropVolumineuseException();
        }
        byte[] octets = flux.readNBytes(Photo.TAILLE_MAX + 1);
        if (octets.length > Photo.TAILLE_MAX) {
            throw new PhotoTropVolumineuseException();
        }
        return octets;
    }

    /** ETag fort d'une image : {@code "photo-12-0-jpg"}, constant puisque la photo est immuable. */
    static String etag(Long photoId, long version, String extension) {
        return Conditionnel.etagImmuable(TYPE, photoId, version, extension);
    }

    /**
     * ETag de la collection : dérivé de la version de l'annonce, incrémentée à chaque
     * ajout ou retrait. Le donneur reçoit en plus les affordances d'écriture.
     */
    private static String etagCollection(Long id, long version, Long donneurId, MediaType media, Long appelantId) {
        String perspective = appelantId != null && appelantId.equals(donneurId) ? "-p" : "";
        return Conditionnel.etagRessource(ControleurAnnonce.TYPE, id, version,
                "photos-" + Conditionnel.variante(media) + perspective);
    }

    private static CollectionModel<?> modeleCollection(Annonce annonce, Long appelantId) {
        boolean donneur = annonce.estDonneePar(appelantId);
        Long id = annonce.getId();
        List<EntityModel<PhotoDto>> photos = annonce.getPhotos().stream()
                .map(photo -> modelePhoto(id, photo, donneur)).toList();
        Link self = lienCollection(id).withSelfRel();
        if (donneur && annonce.getPhotos().size() < Annonce.MAX_PHOTOS) {
            self = self.andAffordance(afford(methodOn(ControleurPhoto.class).ajouter(id, null, null)));
        }
        Link versAnnonce = linkTo(methodOn(ControleurAnnonce.class).detailHal(id, null, null)).withRel("annonce");
        return Pagination.collection(photos, PhotoDto.class, List.of(self, versAnnonce));
    }

    private static EntityModel<PhotoDto> modelePhoto(Long annonceId, Photo photo, boolean donneur) {
        Link self = lienImage(annonceId, photo);
        if (donneur) {
            self = self.andAffordance(afford(methodOn(ControleurPhoto.class).retirer(annonceId, photo.getId(), null)));
        }
        return EntityModel.of(PhotoDto.de(photo), self);
    }
}
