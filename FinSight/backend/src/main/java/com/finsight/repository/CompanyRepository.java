package com.finsight.repository;

import com.finsight.entity.Company;
import java.util.List;
import org.springframework.data.repository.Repository;

public interface CompanyRepository extends Repository<Company, Long> {
  List<Company> findAllByOrderByNameAsc();
}
