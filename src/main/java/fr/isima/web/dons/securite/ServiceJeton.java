package fr.isima.web.dons.securite;

import fr.isima.web.dons.config.ProprietesApplication;
import fr.isima.web.dons.domaine.Utilisateur;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Optional;

/**
 * Jetons d'authentification signés HMAC-SHA256, <b>auto-porteurs</b> :
 * n'importe quelle instance de l'application peut les vérifier avec la clé
 * partagée, sans état serveur ni base de sessions.
 * <pre>
 * jeton  = base64url(charge) + "." + base64url(hmacSha256(cle, base64url(charge)))
 * charge = pseudo + "|" + expirationEpochSeconde + "|" + versionCompte
 * </pre>
 */
@Service
public class ServiceJeton {

    static final int TAILLE_MIN_CLE = 32;
    private static final int TAILLE_MAX_JETON = 512;
    private static final String ALGORITHME = "HmacSHA256";
    private static final String SEPARATEUR = "|";
    private static final Base64.Encoder ENCODEUR = Base64.getUrlEncoder().withoutPadding();
    private static final Base64.Decoder DECODEUR = Base64.getUrlDecoder();

    private final SecretKeySpec cle;
    private final Duration duree;
    private final Clock horloge;

    public ServiceJeton(ProprietesApplication proprietes, Clock horloge) {
        byte[] octets = proprietes.getSecurite().getCleSecrete().getBytes(StandardCharsets.UTF_8);
        if (octets.length < TAILLE_MIN_CLE) {
            throw new IllegalStateException(
                    "app.securite.cle-secrete doit compter au moins " + TAILLE_MIN_CLE + " octets");
        }
        this.cle = new SecretKeySpec(octets, ALGORITHME);
        this.duree = proprietes.getSecurite().getDureeJeton();
        this.horloge = horloge;
    }

    /** Charge utile d'un jeton dont la signature et l'expiration ont été vérifiées. */
    public record ChargeJeton(String pseudo, Instant expiration, int versionCompte) {
    }

    public String emettre(Utilisateur utilisateur) {
        return emettre(utilisateur.getPseudo(), utilisateur.getVersionCompte());
    }

    /** Émission à l'issue d'une authentification (pseudo + mot de passe vérifiés). */
    public String emettre(UtilisateurAuthentifie utilisateur) {
        return emettre(utilisateur.getPseudo(), utilisateur.getVersionCompte());
    }

    /** Date d'expiration d'un jeton valide. */
    public Instant expirationDe(String jeton) {
        return decoder(jeton).map(ChargeJeton::expiration)
                .orElseThrow(() -> new IllegalArgumentException("Jeton invalide"));
    }

    String emettre(String pseudo, int versionCompte) {
        long expiration = Instant.now(horloge).plus(duree).getEpochSecond();
        String charge = encoder(pseudo + SEPARATEUR + expiration + SEPARATEUR + versionCompte);
        return charge + "." + ENCODEUR.encodeToString(signer(charge));
    }

    /** @return le pseudo porté par le jeton s'il est intègre et non expiré. */
    public Optional<String> verifier(String jeton) {
        return decoder(jeton).map(ChargeJeton::pseudo);
    }

    /**
     * Vérifie la signature (comparaison en temps constant) puis l'expiration.
     * La concordance de {@code versionCompte} avec le compte est vérifiée par
     * {@link FiltreJeton}, qui charge l'utilisateur.
     */
    public Optional<ChargeJeton> decoder(String jeton) {
        if (jeton == null || jeton.isEmpty() || jeton.length() > TAILLE_MAX_JETON) {
            return Optional.empty();
        }
        int point = jeton.indexOf('.');
        if (point <= 0 || point != jeton.lastIndexOf('.')) {
            return Optional.empty();
        }
        String charge = jeton.substring(0, point);
        try {
            byte[] signatureRecue = DECODEUR.decode(jeton.substring(point + 1));
            if (!MessageDigest.isEqual(signer(charge), signatureRecue)) {
                return Optional.empty();
            }
            String[] champs = new String(DECODEUR.decode(charge), StandardCharsets.UTF_8).split("\\|", -1);
            if (champs.length != 3 || !champs[0].matches(Utilisateur.MOTIF_PSEUDO)) {
                return Optional.empty();
            }
            Instant expiration = Instant.ofEpochSecond(Long.parseLong(champs[1]));
            if (!expiration.isAfter(Instant.now(horloge))) {
                return Optional.empty();
            }
            return Optional.of(new ChargeJeton(champs[0], expiration, Integer.parseInt(champs[2])));
        } catch (IllegalArgumentException e) {
            // base64 ou nombre mal formé : jeton invalide
            return Optional.empty();
        }
    }

    public Duration getDuree() {
        return duree;
    }

    private static String encoder(String texte) {
        return ENCODEUR.encodeToString(texte.getBytes(StandardCharsets.UTF_8));
    }

    private byte[] signer(String charge) {
        try {
            Mac mac = Mac.getInstance(ALGORITHME);
            mac.init(cle);
            return mac.doFinal(charge.getBytes(StandardCharsets.US_ASCII));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("HMAC-SHA256 indisponible", e);
        }
    }
}
