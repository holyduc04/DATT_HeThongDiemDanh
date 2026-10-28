package com.attendance.module.system.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.servlet.view.RedirectView;

@Controller
public class HomeController {

    @GetMapping("/")
    public RedirectView home() {
        return new RedirectView("/login.html");
    }

    @GetMapping({"/reset-password", "/reset_password"})
    public String resetPassword() {
        return "forward:/reset_password.html";
    }
}
