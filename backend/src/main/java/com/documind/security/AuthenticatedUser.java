package com.documind.security;

import java.security.Principal;

public record AuthenticatedUser(long id) implements Principal {

    @Override
    public String getName() {
        return Long.toString(id);
    }
}
