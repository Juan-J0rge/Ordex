// Pipeline CI/CD do ORDEX.
// Requisitos no Jenkins: JDK 21 (tool 'jdk-21'), Maven (tool 'maven-3.9'), Docker no agente
// (os testes usam Quarkus Dev Services/Testcontainers) e Azure CLI para o deploy.
// Credenciais esperadas (Manage Jenkins > Credentials):
//   acr-credentials (usuário/senha do ACR) e azure-sp (client id/secret do Service Principal) + string 'azure-tenant-id'.
pipeline {
  agent any

  options {
    timestamps()
    timeout(time: 45, unit: 'MINUTES')
    disableConcurrentBuilds()
    buildDiscarder(logRotator(numToKeepStr: '20'))
  }

  tools {
    jdk 'jdk-21'
    maven 'maven-3.9'
  }

  parameters {
    string(name: 'ACR_LOGIN_SERVER', defaultValue: '', description: 'Ex.: ordexacr.azurecr.io')
    string(name: 'AZURE_RESOURCE_GROUP', defaultValue: '', description: 'Resource group do Container App')
    string(name: 'CONTAINER_APP_NAME', defaultValue: '', description: 'Nome do Container App')
    booleanParam(name: 'DEPLOY', defaultValue: false, description: 'Publicar imagem e fazer deploy (somente branch main)')
  }

  environment {
    IMAGE_NAME = 'ordex'
    IMAGE_TAG  = "${env.BUILD_NUMBER}-${env.GIT_COMMIT?.take(7) ?: 'local'}"
  }

  stages {
    stage('Checkout') {
      steps { checkout scm }
    }

    stage('Build') {
      steps { sh 'mvn -B -DskipTests clean package' }
    }

    stage('Test') {
      steps { sh 'mvn -B verify' }
      post {
        always {
          junit allowEmptyResults: true, testResults: '**/target/surefire-reports/*.xml'
        }
      }
    }

    stage('Quality') {
      steps {
        // Regras do maven-enforcer (Java 21+, Spring proibido) rodam na fase validate de todo build.
        // O relatório de cobertura JaCoCo é gerado pelo quarkus-jacoco durante os testes.
        sh 'mvn -B validate'
        archiveArtifacts artifacts: 'target/jacoco-report/**', allowEmptyArchive: true
      }
    }

    stage('Package') {
      steps {
        archiveArtifacts artifacts: 'target/quarkus-app/**', fingerprint: true
        sh 'docker build -t ${IMAGE_NAME}:${IMAGE_TAG} .'
      }
    }

    stage('Push image') {
      when { allOf { branch 'main'; expression { params.DEPLOY && params.ACR_LOGIN_SERVER } } }
      steps {
        withCredentials([usernamePassword(credentialsId: 'acr-credentials', usernameVariable: 'ACR_USER', passwordVariable: 'ACR_PASS')]) {
          sh '''
            echo "$ACR_PASS" | docker login "$ACR_LOGIN_SERVER" -u "$ACR_USER" --password-stdin
            docker tag ${IMAGE_NAME}:${IMAGE_TAG} $ACR_LOGIN_SERVER/${IMAGE_NAME}:${IMAGE_TAG}
            docker push $ACR_LOGIN_SERVER/${IMAGE_NAME}:${IMAGE_TAG}
          '''
        }
      }
    }

    stage('Deploy to Azure') {
      when { allOf { branch 'main'; expression { params.DEPLOY && params.ACR_LOGIN_SERVER } } }
      steps {
        input message: "Fazer deploy da imagem ${env.IMAGE_TAG} na Azure?", ok: 'Deploy'
        withCredentials([
          usernamePassword(credentialsId: 'azure-sp', usernameVariable: 'AZ_CLIENT_ID', passwordVariable: 'AZ_CLIENT_SECRET'),
          string(credentialsId: 'azure-tenant-id', variable: 'AZ_TENANT_ID')
        ]) {
          sh '''
            az login --service-principal -u "$AZ_CLIENT_ID" -p "$AZ_CLIENT_SECRET" --tenant "$AZ_TENANT_ID" >/dev/null
            az containerapp update \
              --name "$CONTAINER_APP_NAME" \
              --resource-group "$AZURE_RESOURCE_GROUP" \
              --image "$ACR_LOGIN_SERVER/${IMAGE_NAME}:${IMAGE_TAG}"
          '''
        }
      }
    }
  }

  post {
    always { cleanWs() }
    failure { echo 'Pipeline falhou: veja os relatórios de teste e o console.' }
  }
}
