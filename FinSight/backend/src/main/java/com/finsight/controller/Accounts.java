package com.finsight.controller;

import static com.finsight.controller.Directory.Response.*;

import com.finsight.security.Security;
import com.finsight.service.Db;
import jakarta.servlet.http.*;
import java.util.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class Accounts {

  final Db db;
  final BCryptPasswordEncoder encoder;

  public Accounts(Db db, BCryptPasswordEncoder encoder) {
    this.db = db;
    this.encoder = encoder;
  }

  record Credentials(String username, String password, String role) {}

  @GetMapping("/auth/csrf")
  Object csrf(CsrfToken token) {
    return ok(token.getToken());
  }

  @PostMapping("/auth/login")
  Object login(
    @RequestBody Credentials c,
    HttpServletRequest req,
    HttpServletResponse res
  ) {
    var rows = db.queryForList(
      "select * from users where username=? and active=true",
      c.username
    );
    if (
      rows.isEmpty() ||
      c.password == null ||
      !encoder.matches(c.password, (String) rows.get(0).get("password_hash"))
    ) throw new org.springframework.security.authentication.BadCredentialsException(
      "Invalid login"
    );
    var user = rows.get(0);
    var context = SecurityContextHolder.createEmptyContext();
    context.setAuthentication(
      new UsernamePasswordAuthenticationToken(
        user.get("username"),
        null,
        List.of(new SimpleGrantedAuthority("ROLE_" + user.get("role")))
      )
    );
    if (req.getSession(false) != null) req.getSession().invalidate();
    SecurityContextHolder.setContext(context);
    new HttpSessionSecurityContextRepository().saveContext(context, req, res);
    return me();
  }

  @GetMapping("/auth/me")
  Object me() {
    return ok(
      db.row(
        "select id,username,role from users where username=?",
        SecurityContextHolder.getContext().getAuthentication().getName()
      )
    );
  }

  @PostMapping("/auth/logout")
  Object logout(HttpServletRequest req) {
    req.getSession().invalidate();
    SecurityContextHolder.clearContext();
    return ok(true);
  }

  @GetMapping("/admin/users")
  Object users() {
    return ok(db.queryForList("select id,username,role,active from users"));
  }

  @PostMapping("/admin/users")
  Object create(@RequestBody Credentials c) {
    if (
      c.username == null ||
      !c.username.matches("[a-zA-Z0-9._-]{3,50}") ||
      !Set.of("ADMIN", "USER").contains(c.role)
    ) throw new IllegalArgumentException("Invalid username or role");
    Security.validate(c.password);
    return ok(
      db.insert(
        "insert into users(username,password_hash,role) values(?,?,?)",
        c.username,
        encoder.encode(c.password),
        c.role
      )
    );
  }
}
