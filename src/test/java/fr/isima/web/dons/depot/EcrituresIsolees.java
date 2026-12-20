package fr.isima.web.dons.depot;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * {@link JdbcTemplate} dont chaque écriture a son point de sauvegarde : une écriture
 * refusée par une contrainte est annulée seule, la transaction du test continue. Sous
 * PostgreSQL, une erreur annulerait sinon toute la transaction (les instructions
 * suivantes échoueraient toutes) ; H2 ne l'exige pas, mais l'accepte. Les mêmes tests
 * de contraintes s'exécutent ainsi sur les deux bases.
 */
class EcrituresIsolees extends JdbcTemplate {

    private static final String POINT = "ecriture";

    EcrituresIsolees(DataSource source) {
        super(source);
    }

    @Override
    public int update(String sql) throws DataAccessException {
        execute("savepoint " + POINT);
        try {
            return super.update(sql);
        } catch (DataAccessException e) {
            execute("rollback to savepoint " + POINT);
            throw e;
        }
    }

    @Override
    public int update(String sql, Object... arguments) throws DataAccessException {
        execute("savepoint " + POINT);
        try {
            return super.update(sql, arguments);
        } catch (DataAccessException e) {
            execute("rollback to savepoint " + POINT);
            throw e;
        }
    }
}
