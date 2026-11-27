package fr.isima.web.dons.web.support;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/**
 * Écriture non conditionnelle sur une ressource qui l'exige :
 * {@code 428 Precondition Required} (RFC 6585). Protège contre la « mise à jour
 * perdue » : le client doit présenter l'ETag de la version qu'il modifie.
 */
public class PreconditionRequiseException extends ErrorResponseException {

    public PreconditionRequiseException() {
        super(HttpStatus.PRECONDITION_REQUIRED, probleme(), null);
    }

    private static ProblemDetail probleme() {
        ProblemDetail probleme = ProblemDetail.forStatusAndDetail(HttpStatus.PRECONDITION_REQUIRED,
                "Cette modification doit être conditionnelle : faites d'abord un GET de la ressource, "
                + "puis renvoyez son ETag dans l'en-tête If-Match.");
        probleme.setTitle("Précondition requise");
        return probleme;
    }
}
