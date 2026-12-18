package com.finsight.service;

import java.sql.Statement;
import java.util.*;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;

@Service
public class Db extends JdbcTemplate {

  public Db(javax.sql.DataSource ds) {
    super(ds);
  }

  public long insert(String sql, Object... params) {
    var holder = new GeneratedKeyHolder();
    update(c -> {
      var s = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
      for (int i = 0; i < params.length; i++) s.setObject(i + 1, params[i]);
      return s;
    }, holder);
    return holder.getKey().longValue();
  }

  public long count(String sql, Object... args) {
    return queryForObject(sql, Long.class, args);
  }

  public Map<String, Object> row(String sql, Object... args) {
    return queryForMap(sql, args);
  }

  public String str(String sql, Object... args) {
    return queryForObject(sql, String.class, args);
  }

  public void audit(
    long user,
    String action,
    String entity,
    long id,
    String detail
  ) {
    update(
      "insert into audit_log(user_id,action,entity,entity_id,detail) values(?,?,?,?,?)",
      user,
      action,
      entity,
      id,
      detail
    );
  }
}
