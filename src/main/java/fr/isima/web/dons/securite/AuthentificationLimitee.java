package fr.isima.web.dons.securite;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.authentication.WebAuthenticationDetails;

/**
 * Entoure l'authentification d'une limitation des tentatives : s'applique à tout ce qui vérifie
 * un mot de passe ({@code POST /jetons} comme HTTP Basic), puisqu'ils partagent ce gestionnaire.
 * L'adresse vient des détails de la requête ({@link WebAuthenticationDetails}) ; sans détails,
 * seule la clé « pseudo » est utilisée.
 */
public class AuthentificationLimitee implements AuthenticationManager {

    private final AuthenticationManager delegue;
    private final LimiteurConnexions limiteur;

    public AuthentificationLimitee(AuthenticationManager delegue, LimiteurConnexions limiteur) {
        this.delegue = delegue;
        this.limiteur = limiteur;
    }

    @Override
    public Authentication authenticate(Authentication demande) throws AuthenticationException {
        String adresse = demande.getDetails() instanceof WebAuthenticationDetails details
                ? details.getRemoteAddress() : "";
        String cle = LimiteurConnexions.cle(demande.getName(), adresse);
        limiteur.verifier(cle);
        try {
            Authentication resultat = delegue.authenticate(demande);
            limiteur.succes(cle);
            return resultat;
        } catch (AuthenticationException e) {
            limiteur.echec(cle);
            throw e;
        }
    }
}
