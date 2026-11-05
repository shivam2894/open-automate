package com.openautomate.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Controller to forward client-side Single Page Application (SPA) browser routes
 * to /index.html so React Router can handle client-side page rendering.
 */
@Controller
public class SpaForwardController {

    @GetMapping(value = {
            "/",
            "/login",
            "/workspace/**",
            "/settings/**",
            "/admin/**",
            "/projects/**"
    })
    public String forwardToSpa() {
        return "forward:/index.html";
    }
}

