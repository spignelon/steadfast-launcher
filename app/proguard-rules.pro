# kotlinx.serialization keeps its own generated serializers via the plugin's consumer rules.
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**

# dnsjava (Safe web) mentions lombok's @Generated, which only exists at its build time.
-dontwarn lombok.Generated
