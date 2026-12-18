package fr.isima.web.dons.web.support;

import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.nio.charset.StandardCharsets;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.ElementType.PARAMETER;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * Longueur maximale d'une chaîne <b>en octets UTF-8</b>, et non en caractères :
 * BCrypt refuse un mot de passe de plus de 72 octets, or « é » en occupe deux.
 * {@code null} est valide (l'absence relève de {@code @NotBlank}).
 */
@Documented
@Constraint(validatedBy = OctetsMax.Validateur.class)
@Target({FIELD, PARAMETER})
@Retention(RUNTIME)
public @interface OctetsMax {

    int value();

    String message() default "{value} octets au plus (un caractère accentué en compte plusieurs)";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};

    final class Validateur implements ConstraintValidator<OctetsMax, CharSequence> {

        private int max;

        @Override
        public void initialize(OctetsMax contrainte) {
            max = contrainte.value();
        }

        @Override
        public boolean isValid(CharSequence valeur, ConstraintValidatorContext contexte) {
            return valeur == null || valeur.toString().getBytes(StandardCharsets.UTF_8).length <= max;
        }
    }
}
