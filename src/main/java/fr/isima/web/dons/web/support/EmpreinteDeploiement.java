package fr.isima.web.dons.web.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.util.DigestUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Empreinte de la version déployée : MD5 (8 caractères) des classes, des gabarits,
 * des ressources statiques et des messages de l'application.
 * <p>
 * Elle entre dans les ETag des représentations ({@link Conditionnel}) : sans elle,
 * une ressource dont les <b>données</b> n'ont pas changé garderait le même ETag
 * après un déploiement qui a changé sa <b>représentation</b> (gabarit, feuille de
 * style, liens HAL…). Le client recevrait {@code 304} et réutiliserait sa page
 * périmée, qui pointe vers l'ancienne feuille de style.
 * <p>
 * Calculée une fois, à partir du seul contenu : toutes les instances d'un même
 * build ont la même empreinte (le répartiteur de charge ne fait pas varier les
 * ETag d'une requête à l'autre), et elle ne change que si l'application change.
 */
public final class EmpreinteDeploiement {

    private static final Logger JOURNAL = LoggerFactory.getLogger(EmpreinteDeploiement.class);

    /** Ce qui façonne une représentation : code, gabarits, ressources statiques, libellés. */
    static final String[] MOTIFS = {
            "classpath*:fr/isima/web/dons/**/*.class",
            "classpath*:templates/**/*.html",
            "classpath*:static/**/*",
            "classpath*:messages*.properties"
    };

    private EmpreinteDeploiement() {
    }

    /** Empreinte de l'application en cours d'exécution (calculée au premier appel). */
    public static String valeur() {
        return Calcul.VALEUR;
    }

    /** Ressources triées par URL (ordre stable), nom et contenu de chacune. */
    public static String calculer(ResourcePatternResolver resolveur, String... motifs) {
        try {
            List<Resource> ressources = new ArrayList<>();
            for (String motif : motifs) {
                for (Resource ressource : resolveur.getResources(motif)) {
                    if (ressource.isReadable()) {
                        ressources.add(ressource);
                    }
                }
            }
            ressources.sort(Comparator.comparing(EmpreinteDeploiement::cle));
            ByteArrayOutputStream contenu = new ByteArrayOutputStream();
            for (Resource ressource : ressources) {
                contenu.write(String.valueOf(ressource.getFilename()).getBytes(StandardCharsets.UTF_8));
                try (InputStream flux = ressource.getInputStream()) {
                    flux.transferTo(contenu);
                }
            }
            return DigestUtils.md5DigestAsHex(contenu.toByteArray()).substring(0, 8);
        } catch (IOException e) {
            throw new UncheckedIOException("Empreinte de déploiement incalculable", e);
        }
    }

    private static String cle(Resource ressource) {
        try {
            return ressource.getURL().toString();
        } catch (IOException e) {
            return String.valueOf(ressource.getDescription());
        }
    }

    /** Initialisation paresseuse et sûre entre fils d'exécution (idiome du « holder »). */
    private static final class Calcul {
        static final String VALEUR = calculer(
                new PathMatchingResourcePatternResolver(EmpreinteDeploiement.class.getClassLoader()), MOTIFS);

        static {
            JOURNAL.info("Empreinte de déploiement (incluse dans les ETag) : {}", VALEUR);
        }
    }
}
