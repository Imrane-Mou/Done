package fr.isima.web.dons.web.annonce;

import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Arrays;

/** Valeurs du paramètre {@code tri} de {@code GET /annonces} (identifiant secondaire : ordre stable). */
public enum TriAnnonce {
    RECENT("recent", Sort.by(Sort.Order.desc("datePublication"), Sort.Order.desc("id"))),
    ANCIEN("ancien", Sort.by(Sort.Order.asc("datePublication"), Sort.Order.asc("id"))),
    TITRE("titre", Sort.by(Sort.Order.asc("titre"), Sort.Order.asc("id")));

    private final String code;
    private final Sort tri;

    TriAnnonce(String code, Sort tri) {
        this.code = code;
        this.tri = tri;
    }

    public String getCode() {
        return code;
    }

    public Sort tri() {
        return tri;
    }

    /** @throws ResponseStatusException {@code 400} pour une valeur inconnue */
    public static TriAnnonce depuis(String code) {
        return Arrays.stream(values()).filter(t -> t.code.equalsIgnoreCase(code)).findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Tri inconnu « " + code + " » : valeurs possibles recent, ancien, titre"));
    }
}
