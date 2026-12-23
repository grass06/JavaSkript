package dev.scriptjava.internal;

import java.lang.classfile.AccessFlags;
import java.lang.classfile.ClassFile;
import java.lang.classfile.FieldModel;
import java.lang.classfile.MethodModel;

/**
 * Makes everything in a compiled class public, except what's private. Scripts and the code they share are in the same
 * package for the compiler, but at run time every class loader has its own packages. Without this, shared code that
 * doesn't say public would compile and then fail.
 */
final class PublicClass {
	private PublicClass() {}

	static CompiledClass of(CompiledClass type) {
		ClassFile files = ClassFile.of();
		return new CompiledClass(type.file(), files.transformClass(files.parse(type.bytes()), (builder, part) -> {
			switch (part) {
				case AccessFlags flags -> builder.withFlags(open(flags));
				case FieldModel field -> builder.transformField(field, (fieldBuilder, element) -> {
					if (element instanceof AccessFlags flags) fieldBuilder.withFlags(open(flags));
					else fieldBuilder.with(element);
				});
				case MethodModel method -> builder.transformMethod(method, (methodBuilder, element) -> {
					if (element instanceof AccessFlags flags) methodBuilder.withFlags(open(flags));
					else methodBuilder.with(element);
				});
				default -> builder.with(part);
			}
		}));
	}

	private static int open(AccessFlags flags) {
		int mask = flags.flagsMask();
		return (mask & ClassFile.ACC_PRIVATE) != 0 ? mask : mask & ~ClassFile.ACC_PROTECTED | ClassFile.ACC_PUBLIC;
	}
}
