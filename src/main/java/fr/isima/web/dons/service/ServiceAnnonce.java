package fr.isima.web.dons.service;

import fr.isima.web.dons.depot.DepotAnnonce;
import fr.isima.web.dons.depot.DepotCategorie;
import fr.isima.web.dons.depot.DepotMotCle;
import fr.isima.web.dons.depot.DepotPhoto;
import fr.isima.web.dons.depot.DepotUtilisateur;
import fr.isima.web.dons.depot.VersionAnnonce;
import fr.isima.web.dons.depot.VersionPhoto;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.Categorie;
import fr.isima.web.dons.domaine.ContenuPhoto;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.EnTeteImage;
import fr.isima.web.dons.domaine.FormatPhoto;
import fr.isima.web.dons.domaine.MotCle;
import fr.isima.web.dons.domaine.Photo;
import fr.isima.web.dons.domaine.RegleMetierException;
import fr.isima.web.dons.domaine.StatutAnnonce;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.domaine.Zone;
import fr.isima.web.dons.service.evenement.AnnoncePubliee;
import fr.isima.web.dons.service.evenement.AnnonceReservee;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static fr.isima.web.dons.depot.SpecificationsAnnonce.aPourDonneur;
import static fr.isima.web.dons.depot.SpecificationsAnnonce.aPourDonneurPseudo;
import static fr.isima.web.dons.depot.SpecificationsAnnonce.correspondA;
import static fr.isima.web.dons.depot.SpecificationsAnnonce.criteres;

/**
 * Règles métier des annonces. Les vérifications d'autorisation sont faites
 * <b>ici</b> (et pas seulement sur les URL) : propriétaire uniquement pour les
 * écritures, {@code 404} pour un brouillon d'autrui.
 * <p>
 * Les entités renvoyées sont entièrement chargées (session fermée ensuite :
 * {@code open-in-view: false}).
 */
@Service
@Transactional(readOnly = true)
public class ServiceAnnonce {

    private final DepotAnnonce depot;
    private final DepotMotCle depotMotCle;
    private final DepotUtilisateur depotUtilisateur;
    private final DepotPhoto depotPhoto;
    private final DepotCategorie depotCategorie;
    private final ApplicationEventPublisher evenements;
    private final Clock horloge;

    public ServiceAnnonce(DepotAnnonce depot, DepotMotCle depotMotCle, DepotUtilisateur depotUtilisateur,
                          DepotPhoto depotPhoto, DepotCategorie depotCategorie,
                          ApplicationEventPublisher evenements, Clock horloge) {
        this.depot = depot;
        this.depotMotCle = depotMotCle;
        this.depotUtilisateur = depotUtilisateur;
        this.depotPhoto = depotPhoto;
        this.depotCategorie = depotCategorie;
        this.evenements = evenements;
        this.horloge = horloge;
    }

    // ------------------------------------------------------------------ lecture

    /** Recherche publique : annonces publiées ou réservées correspondant aux critères. */
    public Page<Annonce> rechercher(CritereRecherche criteresRecherche, Pageable pagination) {
        return charger(depot.findAll(correspondA(criteresRecherche), pagination));
    }

    /** Annonces publiques d'un donneur donné. */
    public Page<Annonce> rechercherDuDonneur(String pseudo, CritereRecherche criteresRecherche, Pageable pagination) {
        return charger(depot.findAll(correspondA(criteresRecherche).and(aPourDonneurPseudo(pseudo)), pagination));
    }

    /** Toutes les annonces de l'appelant, brouillons et annonces retirées compris. */
    public Page<Annonce> rechercherMesAnnonces(Long appelantId, CritereRecherche criteresRecherche, Pageable pagination) {
        return charger(depot.findAll(criteres(criteresRecherche).and(aPourDonneur(appelantId)), pagination));
    }

    /**
     * Validateurs d'une annonce consultable par l'appelant, sans charger l'entité :
     * permet de répondre {@code 304 Not Modified} avant tout chargement ou sérialisation.
     */
    public VersionAnnonce versionConsultable(Long id, Long appelantId) {
        return depot.findVersionById(id)
                .filter(version -> version.estConsultablePar(appelantId))
                .orElseThrow(() -> RessourceIntrouvableException.de("Annonce", id));
    }

    /** @throws RessourceIntrouvableException si l'annonce n'existe pas ou n'est pas consultable par l'appelant */
    public Annonce consulter(Long id, Long appelantId) {
        Annonce annonce = depot.findAvecDetailsById(id)
                .filter(a -> a.estConsultablePar(appelantId))
                .orElseThrow(() -> RessourceIntrouvableException.de("Annonce", id));
        // Photos chargées à part : joindre deux collections multiplierait les lignes.
        return initialiser(annonce);
    }

    /** Annonce que l'appelant peut modifier (formulaire d'édition) : {@code 404} / {@code 403} sinon. */
    public Annonce consulterModifiable(Long id, Long appelantId) {
        return modifiable(id, appelantId, VersionAttendue.QUELCONQUE);
    }

    // ---------------------------------------------------------------- écriture

    @Transactional
    public Annonce creer(Long donneurId, DonneesAnnonce donnees) {
        Utilisateur donneur = depotUtilisateur.findById(donneurId)
                .orElseThrow(() -> RessourceIntrouvableException.de("Utilisateur", donneurId));
        Annonce annonce = new Annonce(donneur, donnees.titre(), donnees.description(), donnees.etat(),
                new Zone(donnees.codePostal(), donnees.ville()), donnees.modeRemise(),
                categorie(donnees.categorie() == null ? Categorie.ID_PAR_DEFAUT : donnees.categorie()));
        annonce.remplacerMotsCles(resoudreMotsCles(donnees.motsCles()));
        boolean publiee = annonce.changerStatut(donnees.statut() == null ? StatutAnnonce.BROUILLON : donnees.statut(),
                Instant.now(horloge));
        Annonce enregistree = depot.saveAndFlush(annonce);
        if (publiee) {
            signalerPublication(enregistree);
        }
        return enregistree;
    }

    /** Remplacement complet ({@code PUT}) ; le statut n'est changé que s'il est fourni. */
    @Transactional
    public Annonce remplacer(Long id, Long appelantId, VersionAttendue attendue, DonneesAnnonce donnees) {
        Annonce annonce = modifiable(id, appelantId, attendue);
        annonce.modifier(donnees.titre(), donnees.description(), donnees.etat(),
                new Zone(donnees.codePostal(), donnees.ville()), donnees.modeRemise());
        annonce.remplacerMotsCles(resoudreMotsCles(donnees.motsCles()));
        if (donnees.categorie() != null) {
            annonce.classerDans(categorie(donnees.categorie()));
        }
        if (donnees.statut() != null) {
            changerStatut(annonce, donnees.statut());
        }
        return depot.saveAndFlush(annonce);
    }

    /** Modification partielle ({@code PATCH}, sémantique JSON Merge Patch : {@code null} = inchangé). */
    @Transactional
    public Annonce modifierPartiellement(Long id, Long appelantId, VersionAttendue attendue,
                                         DonneesAnnonce modifications) {
        Annonce annonce = modifiable(id, appelantId, attendue);
        Zone zone = annonce.getZone();
        if (modifications.codePostal() != null || modifications.ville() != null) {
            zone = new Zone(valeurOu(modifications.codePostal(), zone.getCodePostal()),
                    valeurOu(modifications.ville(), zone.getVille()));
        }
        annonce.modifier(valeurOu(modifications.titre(), annonce.getTitre()),
                valeurOu(modifications.description(), annonce.getDescription()),
                valeurOu(modifications.etat(), annonce.getEtat()),
                zone,
                valeurOu(modifications.modeRemise(), annonce.getModeRemise()));
        if (modifications.motsCles() != null) {
            annonce.remplacerMotsCles(resoudreMotsCles(modifications.motsCles()));
        }
        if (modifications.categorie() != null) {
            annonce.classerDans(categorie(modifications.categorie()));
        }
        if (modifications.reservePour() != null) {
            reserver(annonce, modifications);
        } else if (modifications.statut() != null) {
            changerStatut(annonce, modifications.statut());
        }
        return depot.saveAndFlush(annonce);
    }

    /**
     * Réservation « pour » quelqu'un : le bénéficiaire est cherché par pseudo ({@code 404} s'il
     * n'existe pas) et prévenu une fois la transaction validée.
     */
    private void reserver(Annonce annonce, DonneesAnnonce modifications) {
        if (modifications.statut() != StatutAnnonce.RESERVEE) {
            throw new RegleMetierException("reservePour exige le statut RESERVEE");
        }
        String pseudo = modifications.reservePour().strip().toLowerCase(Locale.ROOT);
        Utilisateur beneficiaire = depotUtilisateur.findByPseudo(pseudo)
                .orElseThrow(() -> RessourceIntrouvableException.de("Utilisateur", pseudo));
        annonce.reserverPour(beneficiaire, Instant.now(horloge));
        evenements.publishEvent(new AnnonceReservee(annonce.getId(), beneficiaire.getId()));
    }

    /** {@code DELETE} : l'annonce est retirée (conservée pour les conversations et l'historique). */
    @Transactional
    public Annonce retirer(Long id, Long appelantId, VersionAttendue attendue) {
        Annonce annonce = modifiable(id, appelantId, attendue);
        changerStatut(annonce, StatutAnnonce.RETIREE);
        return depot.saveAndFlush(annonce);
    }

    @Transactional
    public Annonce remplacerMotsCles(Long id, Long appelantId, VersionAttendue attendue, Set<String> libelles) {
        Annonce annonce = modifiable(id, appelantId, attendue);
        annonce.remplacerMotsCles(resoudreMotsCles(libelles));
        return depot.saveAndFlush(annonce);
    }

    /** Ajout idempotent d'un mot-clé (créé s'il n'existe pas encore) ; sans risque de mise à jour perdue. */
    @Transactional
    public Annonce ajouterMotCle(Long id, Long appelantId, String libelle) {
        Annonce annonce = modifiable(id, appelantId, VersionAttendue.QUELCONQUE);
        resoudreMotsCles(Set.of(libelle)).forEach(annonce::ajouterMotCle);
        return depot.saveAndFlush(annonce);
    }

    @Transactional
    public Annonce retirerMotCle(Long id, Long appelantId, String libelle) {
        Annonce annonce = modifiable(id, appelantId, VersionAttendue.QUELCONQUE);
        annonce.retirerMotCle(libelle);
        return depot.saveAndFlush(annonce);
    }

    // ------------------------------------------------------------------ photos

    /**
     * Validateurs et visibilité d'une photo, sans lire ses octets : permet de répondre
     * {@code 304} sans accès au contenu.
     *
     * @throws RessourceIntrouvableException si la photo n'appartient pas à l'annonce ou n'est pas visible
     */
    public VersionPhoto versionPhoto(Long annonceId, Long photoId, Long appelantId) {
        return depotPhoto.findVersion(annonceId, photoId)
                .filter(version -> version.estConsultablePar(appelantId))
                .orElseThrow(() -> RessourceIntrouvableException.de("Photo", photoId));
    }

    /** Octets d'une photo dont la visibilité a été vérifiée par {@link #versionPhoto}. */
    public byte[] contenuPhoto(VersionPhoto version) {
        return depotPhoto.findOctets(version.id())
                .orElseThrow(() -> RessourceIntrouvableException.de("Photo", version.id()));
    }

    /**
     * Ajoute une photo à l'annonce (donneur uniquement). Le format est reconnu à la
     * signature des octets, jamais au type déclaré par le client.
     *
     * @throws PhotoTropVolumineuseException au-delà de {@link Photo#TAILLE_MAX} octets
     * @throws PhotoInvalideException        si ce n'est pas une image JPEG, PNG ou WebP à l'en-tête bien formé
     * @throws RegleMetierException          au-delà de {@link Photo#PIXELS_MAX} pixels
     * @throws DoublonException              si la même image (même SHA-256) figure déjà dans l'annonce
     */
    @Transactional
    public Photo ajouterPhoto(Long id, Long appelantId, VersionAttendue attendue, byte[] octets) {
        Annonce annonce = modifiable(id, appelantId, attendue);
        if (octets.length > Photo.TAILLE_MAX) {
            throw new PhotoTropVolumineuseException();
        }
        FormatPhoto format = FormatPhoto.reconnaitre(octets).orElseThrow(PhotoInvalideException::new);
        // La signature ne suffit pas : l'en-tête doit être celui d'une vraie image, de taille raisonnable.
        EnTeteImage.Dimensions dimensions = EnTeteImage.dimensions(format, octets)
                .orElseThrow(PhotoInvalideException::new);
        if (dimensions.pixels() > Photo.PIXELS_MAX) {
            throw new RegleMetierException("La photo compte " + dimensions.largeur() + " × " + dimensions.hauteur()
                    + " pixels : " + Photo.PIXELS_MAX / 1_000_000 + " millions au plus, réduisez sa définition");
        }
        String empreinte = Photo.empreinteSha256(octets);
        if (annonce.contientPhoto(empreinte)) {
            throw new DoublonException("photo", "Cette photo figure déjà dans l'annonce");
        }
        Photo photo = annonce.ajouterPhoto(format, octets.length, empreinte, Instant.now(horloge));
        // flush (et non saveAndFlush, dont le merge copierait la nouvelle photo) : la
        // photo est insérée par cascade et reçoit son identifiant, la version de
        // l'annonce est incrémentée.
        depot.flush();
        depotPhoto.save(new ContenuPhoto(photo, octets));
        return photo;
    }

    /** Retrait idempotent d'une photo (donneur uniquement). */
    @Transactional
    public Annonce retirerPhoto(Long id, Long appelantId, Long photoId) {
        Annonce annonce = modifiable(id, appelantId, VersionAttendue.QUELCONQUE);
        annonce.retirerPhoto(photoId);
        depot.flush();
        return annonce;
    }

    // ------------------------------------------------------------------ interne

    /**
     * Annonce visible de l'appelant ({@code 404} sinon), dont il est le donneur
     * ({@code 403} sinon) et dans la version attendue ({@code 412} sinon). Une écriture
     * concurrente validée après ce contrôle est détectée au {@code flush} par
     * {@code @Version} ({@code OptimisticLockingFailureException}, {@code 409}).
     */
    private Annonce modifiable(Long id, Long appelantId, VersionAttendue attendue) {
        Annonce annonce = consulter(id, appelantId);
        if (!annonce.estDonneePar(appelantId)) {
            throw new AccesRefuseException("Seul le donneur peut modifier cette annonce");
        }
        attendue.verifier(annonce.getVersion());
        return annonce;
    }

    /**
     * Applique une transition de statut ; la première publication est signalée
     * (événement traité après validation de la transaction).
     */
    private void changerStatut(Annonce annonce, StatutAnnonce cible) {
        if (annonce.changerStatut(cible, Instant.now(horloge))) {
            signalerPublication(annonce);
        }
    }

    private void signalerPublication(Annonce annonce) {
        evenements.publishEvent(new AnnoncePubliee(annonce.getId(), annonce.getDonneur().getId()));
    }

    /** @throws RegleMetierException si aucune catégorie ne porte cet identifiant */
    private Categorie categorie(Long id) {
        return depotCategorie.findById(id)
                .orElseThrow(() -> new RegleMetierException("Catégorie inconnue : " + id));
    }

    /** Libellés normalisés ; les mots-clés inconnus sont créés. */
    private Set<MotCle> resoudreMotsCles(Collection<String> libelles) {
        if (libelles == null || libelles.isEmpty()) {
            return Set.of();
        }
        Set<String> normalises = libelles.stream().map(MotCle::normaliser)
                .filter(l -> !l.isEmpty()).collect(Collectors.toSet());
        Map<String, MotCle> existants = depotMotCle.findByLibelleIn(normalises).stream()
                .collect(Collectors.toMap(MotCle::getLibelle, Function.identity()));
        Set<MotCle> resultat = new HashSet<>(existants.values());
        normalises.stream().filter(l -> !existants.containsKey(l))
                .map(l -> depotMotCle.save(new MotCle(l)))
                .forEach(resultat::add);
        return resultat;
    }

    /**
     * Initialise les mots-clés et les photos de la page avant fermeture de la session :
     * le premier accès charge ceux de toute la page en une requête
     * ({@code default_batch_fetch_size}).
     */
    private static Page<Annonce> charger(Page<Annonce> page) {
        List<Annonce> contenu = page.getContent();
        contenu.forEach(ServiceAnnonce::initialiser);
        return page;
    }

    /**
     * Associations d'une annonce lues par ses représentations, à initialiser dans la
     * transaction ({@code open-in-view: false}). {@code size()} et non
     * {@code Hibernate.initialize} : les getters renvoient des vues non modifiables.
     */
    static Annonce initialiser(Annonce annonce) {
        annonce.getCategorie().getNom();
        annonce.getMotsCles().size();
        annonce.getPhotos().size();
        if (annonce.getReservataire() != null) {
            annonce.getReservataire().getPseudo();
        }
        return annonce;
    }

    private static <T> T valeurOu(T valeur, T parDefaut) {
        return valeur != null ? valeur : parDefaut;
    }
}
