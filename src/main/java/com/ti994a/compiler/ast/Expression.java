package com.ti994a.compiler.ast;

public sealed interface Expression permits IdentifierExpression, IntegerLiteralExpression, FloatLiteralExpression, StringLiteralExpression, CharacterLiteralExpression, BooleanLiteralExpression, UnaryExpression, BinaryExpression, AssignmentExpression, CallExpression, IndexExpression, MemberAccessExpression, CommaExpression, PostfixExpression, SizeofExpression, CastExpression {
}
