package com.coldchain.user.adapter.persistence;

import com.coldchain.user.application.UserRepository;
import com.coldchain.user.domain.AppUser;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * UserRepository 의 JDBC 구현체 (Outbound Adapter).
 * JdbcClient: Spring 6.1 의 fluent API. sql("...").param(...).query(매퍼).list() 형태로 SQL 을 실행한다.
 */
@Repository
class JdbcUserRepository implements UserRepository {

    // ResultSet 한 행 → AppUser 변환기. DB 컬럼(snake_case)을 명시적으로 읽어 record 생성자에 넣는다.
    private static final RowMapper<AppUser> MAPPER = (rs, i) -> new AppUser(
            rs.getLong("id"), rs.getString("username"), rs.getString("display_name"),
            rs.getString("role"), rs.getString("email"));

    private final JdbcClient jdbc;

    JdbcUserRepository(JdbcClient jdbc) { this.jdbc = jdbc; }

    @Override
    public List<AppUser> findAll() {
        return jdbc.sql("SELECT * FROM app_user WHERE role <> 'SYSTEM' ORDER BY id").query(MAPPER).list();
    }

    @Override
    public Optional<AppUser> findById(long id) {
        return jdbc.sql("SELECT * FROM app_user WHERE id = :id").param("id", id).query(MAPPER).optional();
    }

    @Override
    public Optional<AppUser> findFirstByRole(String role) {
        return jdbc.sql("SELECT * FROM app_user WHERE role = :role ORDER BY id LIMIT 1")
                .param("role", role).query(MAPPER).optional();
    }
}
