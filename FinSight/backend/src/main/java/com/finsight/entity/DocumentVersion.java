package com.finsight.entity;

import jakarta.persistence.*;

@Entity
@Table(name = "document_versions")
public class DocumentVersion {

  @Id
  public Long id;

  @Version
  public long revision;

  public String status;
  public int versionNo;
}
