package com.finsight;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@EnabledIfEnvironmentVariable(
  named = "DB_URL",
  matches = "jdbc:mariadb://localhost:[0-9]+/finsight_test|jdbc:mariadb://127[.]0[.]0[.]1:[0-9]+/finsight_test"
)
class DirectoryTest {

  @Autowired
  MockMvc mvc;

  @Test
  void protectedReports() throws Exception {
    mvc.perform(get("/api/v1/reports")).andExpect(status().isUnauthorized());
  }

  @org.springframework.security.test.context.support.WithMockUser
  @Test
  void protectedAdmin() throws Exception {
    mvc
      .perform(get("/api/v1/ingestion/jobs"))
      .andExpect(status().isForbidden());
  }

  @Test
  void databaseResponds() throws Exception {
    mvc
      .perform(get("/api/v1/health"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.status").value("UP"));
  }

  @org.springframework.security.test.context.support.WithMockUser
  @Test
  void tenActiveCompanies() throws Exception {
    mvc
      .perform(get("/api/v1/companies"))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.data.length()").value(10))
      .andExpect(
        jsonPath(
          "$.data[?(@.active == true)]",
          org.hamcrest.Matchers.hasSize(10)
        )
      );
  }
}
