package com.coldchain.user.adapter.web;

import com.coldchain.user.application.UserRepository;
import com.coldchain.user.domain.AppUser;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * [Inbound Adapter] GET /api/users — 작업자 선택 드롭다운용 사용자 목록. 업무 로직 없이 Repository 를 바로 호출하는 단순 조회.
 */
@RestController
@RequestMapping("/api/users")
class UserController {
    private final UserRepository users;

    UserController(UserRepository users) { this.users = users; }

    @GetMapping
    List<AppUser> list() { return users.findAll(); }
}
