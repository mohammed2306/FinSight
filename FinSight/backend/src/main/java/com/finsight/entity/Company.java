package com.finsight.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "companies")
public class Company {

  @Id
  private Long id;

  private String name, symbol, exchange, industry;
  private boolean active;

  public Long getId() {
    return id;
  }

  public String getName() {
    return name;
  }

  public String getSymbol() {
    return symbol;
  }

  public String getExchange() {
    return exchange;
  }

  public String getIndustry() {
    return industry;
  }

  public boolean isActive() {
    return active;
  }
}
