package com.finsight.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "jobs")
public class Job {

  @Id
  public Long id;

  @Version
  public long revision;

  public String status;
}
