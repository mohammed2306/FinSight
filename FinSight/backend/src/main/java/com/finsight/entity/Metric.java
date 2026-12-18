package com.finsight.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "financial_metrics")
public class Metric {

  @Id
  public Long id;

  public Long versionId;
  public String metricCode;

  @Column(precision = 24, scale = 4)
  public java.math.BigDecimal value;
}
