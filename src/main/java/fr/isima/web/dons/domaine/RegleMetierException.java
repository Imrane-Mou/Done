package fr.isima.web.dons.domaine;

/**
 * Violation d'une règle métier ou d'un invariant du domaine
 * (traduite en {@code 422 Unprocessable Entity}).
 */
public class RegleMetierException extends RuntimeException {

    public RegleMetierException(String message) {
        super(message);
    }
}
