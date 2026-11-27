package fr.isima.web.dons;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Point d'entrée de la plateforme de dons.
 * <p>
 * Application autonome : le serveur web (Tomcat) est embarqué dans le jar
 * exécutable {@code plateforme-dons.jar}.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class ApplicationDons {

    public static void main(String[] args) {
        SpringApplication.run(ApplicationDons.class, args);
    }
}
