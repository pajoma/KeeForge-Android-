plugins { kotlin("jvm") version "2.4.21"; application }
dependencies { implementation("app.keemobile:kotpass:0.13.0") }
application { mainClass.set("MainKt") }
