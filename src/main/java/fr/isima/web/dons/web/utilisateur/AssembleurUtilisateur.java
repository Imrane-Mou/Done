package fr.isima.web.dons.web.utilisateur;

import fr.isima.web.dons.depot.BilanAvis;
import fr.isima.web.dons.domaine.Utilisateur;
import fr.isima.web.dons.web.avis.ControleurAvis;
import org.springframework.hateoas.EntityModel;
import org.springframework.hateoas.server.RepresentationModelAssembler;
import org.springframework.stereotype.Component;

import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.linkTo;
import static org.springframework.hateoas.server.mvc.WebMvcLinkBuilder.methodOn;

/** Profil public HAL ; liens construits dynamiquement (corrects derrière un reverse proxy). */
@Component
public class AssembleurUtilisateur implements RepresentationModelAssembler<Utilisateur, EntityModel<UtilisateurDto>> {

    @Override
    public EntityModel<UtilisateurDto> toModel(Utilisateur utilisateur) {
        return modele(UtilisateurDto.publicDe(utilisateur));
    }

    /** Profil public avec le bilan des avis reçus. */
    public EntityModel<UtilisateurDto> toModel(Utilisateur utilisateur, BilanAvis bilan) {
        return modele(UtilisateurDto.publicDe(utilisateur, bilan));
    }

    private static EntityModel<UtilisateurDto> modele(UtilisateurDto profil) {
        return EntityModel.of(profil,
                linkTo(methodOn(ControleurUtilisateur.class).detailHal(profil.pseudo(), null)).withSelfRel(),
                ControleurAvis.lienAvisRecus(profil.pseudo()));
    }
}
