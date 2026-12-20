package fr.isima.web.dons.securite;

import fr.isima.web.dons.service.AccesRefuseException;
import fr.isima.web.dons.web.support.EcrivainProbleme;
import fr.isima.web.dons.web.support.TypesMedias;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

import java.io.IOException;

/** {@code 403} négocié : page HTML d'erreur ou {@code application/problem+json}. */
@Component
public class GestionnaireAccesRefuse implements AccessDeniedHandler {

    private final EcrivainProbleme ecrivain;

    public GestionnaireAccesRefuse(EcrivainProbleme ecrivain) {
        this.ecrivain = ecrivain;
    }

    @Override
    public void handle(HttpServletRequest requete, HttpServletResponse reponse,
                       AccessDeniedException exception) throws IOException {
        // Les refus des services (AccesRefuseException) énoncent la règle appliquée, rédigée pour
        // l'utilisateur et sans donnée sensible ; les autres refus restent génériques.
        String detail = exception instanceof CsrfException
                ? "Jeton CSRF absent ou invalide : rechargez le formulaire avant de le soumettre."
                : exception instanceof AccesRefuseException refus ? refus.getMessage()
                : "Vous n'avez pas les droits nécessaires pour effectuer cette action.";
        if (TypesMedias.prefereHtml(requete)) {
            reponse.sendError(HttpStatus.FORBIDDEN.value(), detail);
            return;
        }
        ecrivain.ecrire(requete, reponse, HttpStatus.FORBIDDEN, "acces-refuse", "Accès refusé", detail);
    }
}
