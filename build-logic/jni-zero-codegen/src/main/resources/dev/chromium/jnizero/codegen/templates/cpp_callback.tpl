static ${returnType} Java_${className}_${methodName}(JNIEnv* env${parameters}) {
  static std::atomic<jmethodID> cached_method_id(nullptr);
  jclass clazz = ${classAccessor}(env);
${preparation}  ::jni_zero::internal::JniJavaCallContext<${checked}> call_context;
  call_context.Init<::jni_zero::MethodID::${methodKind}>(env, clazz, "${javaMethodName}", "${descriptor}", &cached_method_id);
${callBody}}
