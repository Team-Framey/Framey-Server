package framey.security.domain.model;

public sealed interface AuthPrincipal permits AuthenticatedMember, AuthenticatedVisitor {
}
