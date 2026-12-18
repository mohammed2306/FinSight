package com.finsight.repository;

import com.finsight.entity.*;

public interface DocumentRepository
  extends org.springframework.data.repository.Repository<DocumentVersion, Long>
{
  java.util.Optional<DocumentVersion> findById(Long id);
}
