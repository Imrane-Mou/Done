package fr.isima.web.dons.web.utilisateur;

import fr.isima.web.dons.config.ConfigurationCache;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.service.ServiceUtilisateur;
import fr.isima.web.dons.web.support.Conditionnel;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.validation.Valid;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.IanaLinkRelations;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.context.request.ServletWebRequest;

/** Ressource utilisateur, adressée par pseudo : {@code /utilisateurs/{pseudo}}. */
@Controller
@RequestMapping("/utilisateurs")
public class ControleurUtilisateur {

    static final MediaType[] PRODUITS_HAL = {TypesMedias.HAL_TYPE, TypesMedias.HAL_FORMS_TYPE, MediaType.APPLICATION_JSON};

    private final ServiceUtilisateur service;
    private final AssembleurUtilisateur assembleur;

    public ControleurUtilisateur(ServiceUtilisateur service, AssembleurUtilisateur assembleur) {
        this.service = service;
        this.assembleur = assembleur;
    }

    /** Inscription par un client d'API : {@code 201 Created} + {@code Location}. */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<UtilisateurDto>> inscrire(@Valid @RequestBody FormulaireInscription formulaire) {
        Utilisateur utilisateur = service.inscrire(formulaire.getPseudo(), formulaire.getEmail(),
                formulaire.getMotDePasse(), formulaire.getNomAffichage());
        EntityModel<UtilisateurDto> modele = assembleur.toModel(utilisateur);
        return ResponseEntity.created(modele.getRequiredLink(IanaLinkRelations.SELF).toUri()).body(modele);
    }

    /** Profil public : identique pour tous les appelants, donc cacheable en cache partagé. */
    @GetMapping(value = "/{pseudo}",
            produces = {TypesMedias.HAL, TypesMedias.HAL_FORMS, MediaType.APPLICATION_JSON_VALUE})
    public ResponseEntity<EntityModel<UtilisateurDto>> detailHal(@PathVariable String pseudo,
                                                                 ServletWebRequest requete) {
        Utilisateur utilisateur = service.parPseudo(pseudo);
        MediaType media = TypesMedias.choisir(requete.getRequest(), PRODUITS_HAL);
        String etag = Conditionnel.etagRessource("utilisateur", utilisateur.getId(), utilisateur.getVersion(), media);
        if (Conditionnel.nonModifie(requete, etag, utilisateur.getDateModification(), ConfigurationCache.PUBLIC_COURT)) {
            return null;
        }
        return ResponseEntity.ok().cacheControl(ConfigurationCache.PUBLIC_COURT).body(assembleur.toModel(utilisateur));
    }
}
