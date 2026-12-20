package fr.isima.web.dons.web.utilisateur;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.depot.BilanAvis;
import fr.isima.web.dons.domaine.Annonce;
import fr.isima.web.dons.domaine.CritereRecherche;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.securite.Appelant;
import fr.isima.web.dons.securite.UtilisateurAuthentifie;
import fr.isima.web.dons.service.DoublonException;
import fr.isima.web.dons.service.ServiceAnnonce;
import fr.isima.web.dons.service.ServiceAvis;
import fr.isima.web.dons.service.ServiceBlocage;
import fr.isima.web.dons.service.ServiceUtilisateur;
import fr.isima.web.dons.web.annonce.AnnonceDto;
import fr.isima.web.dons.web.annonce.TriAnnonce;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.PageDto;
import fr.isima.web.dons.web.support.Redirections;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.servlet.ModelAndView;

import java.time.Instant;

/** Ressource utilisateur, adressée par pseudo : {@code /utilisateurs/{pseudo}} ; inscription. */
@Controller
public class ControleurUtilisateur {

    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};
    private static final int ANNONCES_PAR_PAGE = 12;

    private final ServiceUtilisateur service;
    private final ServiceAnnonce serviceAnnonce;
    private final ServiceBlocage serviceBlocage;
    private final ServiceAvis serviceAvis;
    private final AssembleurUtilisateur assembleur;

    public ControleurUtilisateur(ServiceUtilisateur service, ServiceAnnonce serviceAnnonce,
                                 ServiceBlocage serviceBlocage, ServiceAvis serviceAvis,
                                 AssembleurUtilisateur assembleur) {
        this.service = service;
        this.serviceAnnonce = serviceAnnonce;
        this.serviceBlocage = serviceBlocage;
        this.serviceAvis = serviceAvis;
        this.assembleur = assembleur;
    }

    // ------------------------------------------------------------- inscription

    /** Inscription par un client d'API : {@code 201 Created} + {@code Location}. */
    @PostMapping(value = "/utilisateurs", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<UtilisateurDto>> inscrire(@Valid @RequestBody FormulaireInscription formulaire) {
        Utilisateur utilisateur = service.inscrire(formulaire.getPseudo(), formulaire.getEmail(),
                formulaire.getMotDePasse(), formulaire.getNomAffichage());
        EntityModel<UtilisateurDto> modele = assembleur.toModel(utilisateur);
        return ResponseEntity.created(modele.getRequiredLink(IanaLinkRelations.SELF).toUri()).body(modele);
    }

    /** Inscription depuis le formulaire HTML : {@code 303} vers la connexion. */
    @PostMapping(value = "/utilisateurs", consumes = MediaType.APPLICATION_FORM_URLENCODED_VALUE)
    public ModelAndView inscrireDepuisFormulaire(@Valid @ModelAttribute("formulaire") FormulaireInscription formulaire,
                                                 BindingResult erreurs, Model modele) {
        if (!erreurs.hasErrors()) {
            try {
                service.inscrire(formulaire.getPseudo(), formulaire.getEmail(),
                        formulaire.getMotDePasse(), formulaire.getNomAffichage());
                return Redirections.voirAutre("/connexion?message=inscription-reussie");
            } catch (DoublonException e) {
                erreurs.rejectValue(e.getChamp(), "doublon", e.getMessage());
                return formulaireInscription(modele, HttpStatus.CONFLICT);
            }
        }
        return formulaireInscription(modele, HttpStatus.BAD_REQUEST);
    }

    /** Affordance HTML : formulaire d'inscription. */
    @GetMapping(value = "/inscription", produces = MediaType.TEXT_HTML_VALUE)
    public String inscriptionHtml(Model modele, ServletWebRequest requete) {
        Conditionnel.cache(requete, ConfigurationCache.AUCUN);
        modele.addAttribute("formulaire", new FormulaireInscription());
        return "utilisateur/inscription";
    }

    private static ModelAndView formulaireInscription(Model modele, HttpStatus statut) {
        modele.asMap().computeIfPresent("formulaire", (cle, valeur) -> {
            ((FormulaireInscription) valeur).setMotDePasse(null);
            return valeur;
        });
        ModelAndView vue = new ModelAndView("utilisateur/inscription", modele.asMap());
        vue.setStatus(statut);
        return vue;
    }

    // ----------------------------------------------------------------- profil

    /**
     * Profil public : identique pour tous les appelants, donc cacheable en cache partagé.
     * Le bilan des avis en fait partie : un nouvel avis change l'ETag (les avis ne sont
     * jamais modifiés ni supprimés, leur nombre suffit) et la date de dernière modification.
     */
    @GetMapping(value = "/utilisateurs/{pseudo}",
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<UtilisateurDto>> detailHal(@PathVariable String pseudo,
                                                                 ServletWebRequest requete) {
        Utilisateur utilisateur = service.parPseudo(pseudo);
        BilanAvis bilan = serviceAvis.bilan(utilisateur.getId());
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        String etag = Conditionnel.etagRessource("utilisateur", utilisateur.getId(), utilisateur.getVersion(),
                Conditionnel.variante(media) + "-a" + bilan.nombre());
        if (Conditionnel.nonModifie(requete, etag, plusRecente(utilisateur.getDateModification(), bilan.dernierAvis()),
                ConfigurationCache.PUBLIC_COURT)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PUBLIC_COURT)
                .body(assembleur.toModel(utilisateur, bilan));
    }

    private static Instant plusRecente(Instant date, Instant autre) {
        return autre != null && autre.isAfter(date) ? autre : date;
    }

    /** Profil public HTML et annonces publiées du membre. */
    @GetMapping(value = "/utilisateurs/{pseudo}", produces = MediaType.TEXT_HTML_VALUE)
    public String detailHtml(@PathVariable String pseudo, @RequestParam(defaultValue = "0") int page,
                             Model modele, ServletWebRequest requete) {
        Utilisateur utilisateur = service.parPseudo(pseudo);
        Page<Annonce> annonces = serviceAnnonce.rechercherDuDonneur(pseudo, new CritereRecherche(),
                PageRequest.of(Math.max(page, 0), ANNONCES_PAR_PAGE, TriAnnonce.RECENT.tri()));
        // La page HTML contient la navigation de l'appelant : validateur et cache en dépendent.
        Long appelant = Appelant.courant().map(UtilisateurAuthentifie::getId).orElse(null);
        CacheControl cache = ConfigurationCache.pourLecturePublique(appelant != null);
        // Bouton « Bloquer » / « Débloquer » : l'état du blocage fait partie de la page.
        boolean bloque = serviceBlocage.aBloque(appelant, utilisateur.getId());
        BilanAvis bilan = serviceAvis.bilan(utilisateur.getId());
        String etag = Conditionnel.etagCollection(annonces, MediaType.TEXT_HTML,
                "utilisateur=" + utilisateur.getId() + ":" + utilisateur.getVersion()
                + "|" + Conditionnel.requeteNormalisee(requete.getRequest()) + "|appelant=" + appelant
                + "|bloque=" + bloque + "|avis=" + bilan.nombre());
        if (Conditionnel.nonModifie(requete, etag, null, cache)) {
            return null;
        }
        Conditionnel.cache(requete, cache);
        modele.addAttribute("utilisateur", UtilisateurDto.publicDe(utilisateur, bilan))
                .addAttribute("estMoi", utilisateur.getId().equals(appelant))
                .addAttribute("bloque", bloque)
                .addAttribute("annonces", annonces.map(a -> AnnonceDto.de(a, null)).getContent())
                .addAttribute("page", PageDto.de(annonces));
        return "utilisateur/profil";
    }
}
