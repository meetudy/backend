package com.example.demo.admin.repository;

import com.example.demo.admin.entity.Admin;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;

/** 로그인 ID로 기존 운영 계정을 조회한다. 공개 회원가입은 제공하지 않는다. */
public interface AdminRepository extends JpaRepository<Admin, Long> {
    Optional<Admin> findByLoginId(String loginId);
}
