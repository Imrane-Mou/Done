package fr.isima.web.dons.web.utilisateur;

import fr.isima.web.dons.domaine.Utilisateur;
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
        return EntityModel.of(UtilisateurDto.publicDe(utilisateur),
                linkTo(methodOn(ControleurUtilisateur.class).detailHal(utilisateur.getPseudo(), null)).withSelfRel());
    }
}
