package com.jedimatt42.expanse.ast;

public sealed interface Expression
    permits IdentifierExpression,
        IntegerLiteralExpression,
        FloatLiteralExpression,
        StringLiteralExpression,
        CharacterLiteralExpression,
        BooleanLiteralExpression,
        UnaryExpression,
        BinaryExpression,
        AssignmentExpression,
        CallExpression,
        IndexExpression,
        MemberAccessExpression,
        CommaExpression,
        PostfixExpression,
        SizeofExpression,
        CastExpression {}
