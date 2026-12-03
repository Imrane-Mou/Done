package fr.isima.web.dons.client;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Développement des liens paramétrés ({@code "templated": true}) pour la forme que
 * publie le serveur : une expression de requête {@code {?a,b,c}} (RFC 6570, niveau 3).
 * Les variables sans valeur sont omises ; l'ordre est celui du modèle.
 */
public final class ModeleUri {

    private static final Pattern REQUETE = Pattern.compile("\\{\\?([^}]*)}");

    private ModeleUri() {
    }

    public static String developper(String modele, Map<String, String> valeurs) {
        Matcher expression = REQUETE.matcher(modele);
        if (!expression.find()) {
            return modele;
        }
        List<String> paires = new ArrayList<>();
        for (String variable : expression.group(1).split(",")) {
            String valeur = valeurs.get(variable.strip());
            if (valeur != null) {
                paires.add(variable.strip() + "=" + URLEncoder.encode(valeur, StandardCharsets.UTF_8));
            }
        }
        String base = modele.substring(0, expression.start());
        return paires.isEmpty() ? base : base + "?" + String.join("&", paires);
    }
}
