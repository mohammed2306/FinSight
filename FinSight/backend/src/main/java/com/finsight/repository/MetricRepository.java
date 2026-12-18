package com.finsight.repository;

import com.finsight.entity.*;

public interface MetricRepository
  extends org.springframework.data.repository.Repository<Metric, Long>
{
  java.util.Optional<Metric> findById(Long id);
}
